"""Полный словарь Qwen3.5. Не применяется грамматика, обрезка ответа по скобке или повторная попытка."""
from shared import (HERE, BASE, INTENT, LABEL, CLASSES, LOCAL, compact, digest, old_path, require, sha,
                    PEFT_FILES, hashes)
from prompts import prompt
import time
old_path()
import torch
from torch.nn import functional as F
from model import Classifier
from peft import PeftModel
from transformers import DynamicCache
from pins import MODEL

SHARD=BASE/"model.safetensors-00001-of-00001.safetensors"


class SlotModel:
    """Та же текстовая основа. Таблица поступает на GPU частями без второй постоянной копии на CPU."""
    def __init__(self):
        from accelerate import init_empty_weights
        from safetensors import safe_open
        from transformers import AutoTokenizer,Qwen3_5TextConfig,Qwen3_5TextModel
        from environment import check_lock
        start=time.monotonic()
        check_lock()
        torch.manual_seed(1313)
        tok=self.tokenizer=AutoTokenizer.from_pretrained(BASE,local_files_only=True)
        self.ids=[tok.encode(c,add_special_tokens=False)[0] for c in LABEL]
        cfg=Qwen3_5TextConfig.from_pretrained(BASE,local_files_only=True)
        require(cfg.tie_word_embeddings and cfg.model_type=="qwen3_5_text","Тип модели")
        cfg.use_cache=False
        cfg._attn_implementation="sdpa"
        cfg._name_or_path=str(BASE)
        with init_empty_weights(include_buffers=False):
            net=Qwen3_5TextModel(cfg)
        prefix="model.language_model."
        state={}
        # Отдельные чтения ограничивают рабочий набор процесса при давлении RAM на Windows.
        with safe_open(SHARD,framework="pt",device="cpu",backend="pread") as f:
            for name in f.keys():
                if not name.startswith(prefix):
                    continue
                key=name.removeprefix(prefix)
                if key=="embed_tokens.weight":
                    src=f.get_slice(name)
                    require(src.get_shape()==[248320,2048] and src.get_dtype()=="BF16","Словарь")
                    weight=torch.empty(src.get_shape(),dtype=torch.float16,device="cuda")
                    for j in range(0,len(weight),8192):
                        end=min(j+8192,len(weight))
                        weight[j:end].copy_(src[j:end].to(dtype=torch.float16))
                    state[key]=weight
                else:
                    state[key]=f.get_tensor(name).to(device="cuda",dtype=torch.float16)
        net.load_state_dict(state,strict=True,assign=True)
        net.rotary_emb.cuda()
        net.requires_grad_(False)
        self.net=net.eval()
        self.base_parameters=sum(p.numel() for p in net.parameters())
        self.load_seconds=round(time.monotonic()-start,3)
        print("Loaded slots",self.base_parameters,self.load_seconds,flush=True)

    def embed(self,tokens):
        ids=torch.nn.utils.rnn.pad_sequence([torch.tensor(t) for t in tokens],batch_first=True,padding_value=0)
        return F.embedding(ids.cuda(),self.output)


def load_model(adapter=None,slots=True):
    require(list(BASE.glob("*.safetensors"))==[SHARD] and sha(SHARD)==MODEL,"Подмена источника основы")
    model=SlotModel() if slots else Classifier()
    require(model.base_parameters==1881825088 and model.ids==list(range(32,47)), "Текстовый профиль")
    if adapter:
        model.net=PeftModel.from_pretrained(model.net,str(adapter),is_trainable=False,
                        strict_adapter_check="error",local_files_only=True).eval()
    require(not any(p.requires_grad for p in model.net.parameters()),"Ожидались замороженные параметры")
    require(model.tokenizer.eos_token_id==248046 and model.tokenizer.pad_token_id==248044 and
            model.tokenizer.encode("<|im_end|>",add_special_tokens=False)==[248046],"Граница сообщения")
    if slots:
        # Вес LM head связан с embedding. Всё пространство ответов, включая Unicode и EOS.
        table=model.net.get_input_embeddings().weight
        require(tuple(table.shape)==(248320,2048) and table.dtype==torch.float16,"LM head")
        require(table.is_cuda,"Таблица должна быть на GPU")
        model.output=table.detach()
    return model


def describe(model):
    return dict(base=model.base_parameters,trainable=sum(p.numel() for p in model.net.parameters() if p.requires_grad),
                lora=sum(p.numel() for k,p in model.net.named_parameters() if "lora_" in k),
                base_load_s=model.load_seconds)


@torch.no_grad()
def decode(model,inputs,limit,monitor,compare=None):
    net=model.net.get_base_model() if isinstance(model.net,PeftModel) else model.net
    net.eval()
    tok=model.tokenizer
    start=time.perf_counter()
    n=len(inputs)
    width=max(map(len,inputs))
    require(width+limit<=1280,"Контекст")
    ids=torch.tensor([[tok.pad_token_id]*(width-len(seq))+seq for seq in inputs],device="cuda")
    mask=torch.arange(width,device="cuda")[None,:]>=torch.tensor([width-len(s) for s in inputs],device="cuda")[:,None]
    positions=mask.long().cumsum(-1).clamp(min=1)-1
    cache=DynamicCache(config=net.config)
    full=net.config.layer_types.index("full_attention")
    dense=ids
    seqs=[[] for _ in inputs]
    stopped=[False]*n
    logs=[[] for _ in inputs]
    durations=[None]*n
    ttft=None
    for step in range(limit):
        if step%5==0:
            monitor.guard(f"decode:{step}")
        hidden=net(inputs_embeds=F.embedding(ids,model.output),attention_mask=mask,
                    position_ids=positions,cache=cache,use_cache=True).last_hidden_state
        require(cache.get_seq_length(full)==width+step,"Длина кэша")
        logits=F.linear(hidden[:,-1,:],model.output)
        maximum,next_token=logits.max(-1)
        require(bool(torch.isfinite(logits).all()),"Неконечные логиты")
        if compare is not None:
            all_pos=mask.long().cumsum(-1).clamp(min=1)-1
            ref=net(inputs_embeds=F.embedding(dense,model.output),attention_mask=mask,
                    position_ids=all_pos,use_cache=False).last_hidden_state[:,-1]
            alt=F.linear(ref,model.output)
            similarity=F.cosine_similarity(alt.float(),logits.float(),dim=-1)
            regret=alt.max(-1).values-alt.gather(1,next_token[:,None]).squeeze(1)
            info=dict(step=step,length=cache.get_seq_length(full),minimum_cosine=similarity.min().item(),
                      greedy_equal=int((alt.argmax(-1)==next_token).sum().item()),n=n,max_regret=regret.max().item())
            compare.append(info)
            require(info["minimum_cosine"]>.995 and info["max_regret"]<=.25,"Расхождение KV и полного префикса")
            dense=torch.cat((dense,next_token[:,None]),dim=1)
        pairs=torch.stack([next_token.float(),maximum.float()],-1).tolist()
        elapsed=time.perf_counter()-start
        if not step:
            ttft=elapsed
        for i,(token,top) in enumerate(pairs):
            if stopped[i]:
                continue
            logs[i].append(top)
            seqs[i].append(int(token))
            if token==tok.eos_token_id:
                stopped[i]=True
                durations[i]=elapsed
        if all(stopped):
            break
        ids=next_token[:,None]
        positions=positions[:,-1:]+1
        mask=torch.cat((mask,torch.ones_like(ids,dtype=torch.bool)),dim=1)
    total=time.perf_counter()-start
    return [dict(tokens=len(inp),input_sha256=digest(inp),output_ids=seq,
            raw=tok.decode(seq[:-1] if stop else seq,skip_special_tokens=False,clean_up_tokenization_spaces=False),
            ended=stop,max_logits=log,seconds=round(t or total,6),ttft_s=round(ttft,6),
            batch_s=round(total,6),batch=n) for inp,seq,stop,log,t in zip(
                    inputs,seqs,stopped,logs,durations,strict=True)]


def cache_control(model,monitor):
    examples=[("A","Отметь три литра тестового удоя"),("F","Записи склада технического стенда за май"),
              ("I","Поставь на вторник 11:31 событие: технический контроль")]
    inputs=[prompt(model.tokenizer,[],text,code,None) for code,text in examples]
    audit=[]
    monitor.phase="cache_check"
    decode(model,inputs,6,monitor,audit)
    require(len(audit)>=2 and len({len(x) for x in inputs})>=2,"Короткая проверка")
    return audit


def probe():
    """Проверка чтения весов, полного словаря и кэша на локальных технических строках. Нет оптимизатора."""
    from hardware import measured
    from shared import ROOT,save,now
    from fields import parse
    folder=ROOT/"build/slots13"/("probe-"+str(time.time_ns()))
    with measured(folder,"probe") as (guard,meta):
        with torch.no_grad():
            net=load_model()
            meta.update(describe(net))
            guard.phase="technical"
            batch=[("A","Отметь три литра тестового удоя"),("F","Записи склада технического стенда за май"),
                    ("J","Нет, ставь пятнадцать штук"),("B","Продано 17 кг пробного зерна в общей сложности за 728 рублей"),
                    ("I","Поставь на вторник 11:31 событие: технический контроль"),("M","Добро пожаловать на стенд")]
            inputs=[prompt(net.tokenizer,[],text,code,"A" if code=="J" else None) for code,text in batch]
            rows=decode(net,inputs,90,guard)
            for x in rows:
                print(x["tokens"],len(x["output_ids"]),x["seconds"],x["ended"],x["raw"][:180],flush=True)
            meta["batch_time"]=rows[-1]["batch_s"]
            meta["tokens_out"]=sum(len(r["output_ids"]) for r in rows)
            save(folder/"technical.json",rows)
            for i in [0,2,4]:
                pair=decode(net,[inputs[i]],3,guard)[0]
                print("Контроль слева",i,pair["output_ids"]==rows[i]["output_ids"][:3],flush=True)
            print(folder,flush=True)


if __name__=="__main__":
    probe()
