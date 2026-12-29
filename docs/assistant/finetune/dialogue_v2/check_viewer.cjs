// Изолированная проверка собственного локального артефакта. Пакеты и браузер не устанавливаются.
const assert=require("node:assert/strict")
const path=require("node:path")
const fs=require("node:fs")
const {createHash}=require("node:crypto")
const {pathToFileURL}=require("node:url")
const {chromium}=require(process.env.PLAYWRIGHT_CORE || "playwright-core")
const preview=process.argv.includes("--dev")
const n=preview?500:1000
const root=path.resolve(__dirname,"../../../..")
const local=preview?path.join(root,"build/dialogue135/preview/dev.html"):path.join(__dirname,"results/PILOT.html")
const prefix=preview?"du":"pu"
async function check(){
  assert.ok(fs.existsSync(local))
  const browser=await chromium.launch({headless:true,args:["--disable-background-networking","--disable-sync","--no-first-run"]})
  const checks=[]
  try{
    for(const width of [1440,390]){
      const context=await browser.newContext({viewport:{width,height:930},offline:true,serviceWorkers:"block"})
      const page=await context.newPage()
      const errors=[],external=[]
      page.on("pageerror",err=>errors.push(err.message))
      page.on("request",r=>{if(!r.url().startsWith("file:"))external.push(r.url())})
      await page.goto(pathToFileURL(local).href+"#"+prefix+"0033")
      await page.locator("#columns").waitFor({timeout:8000})
      assert.equal(await page.locator(".item").count(),n)
      assert.equal(await page.locator(".tile").count(),3)
      assert.equal(await page.locator('.item[aria-current="true"]').getAttribute("data-key"),prefix+"0033")
      const overflows=await page.evaluate(()=>document.documentElement.scrollWidth-innerWidth)
      assert.equal(overflows,0)
      const filters=["gained","lost","removed","bad","newcard","wrongrepeat","consent","sales","risk","dictates","pairs","reset","invalid","failures","daily","stress"]
      const results={}
      for(const reference of ["nlu","previous"]){
        results[reference]={}
        await page.locator("#reference").selectOption(reference)
        for(const field of filters){
          await page.locator("#scope").selectOption(field)
          const found=await page.locator(".item").count()
          results[reference][field]=found
          const caption=await page.locator("#scope option:checked").textContent()
          assert.equal(found,Number(caption.split(" · ").at(-1)))
          if(found>0){
            assert.equal(await page.locator(".tile").count(),3)
            assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth-innerWidth),0)
          }
          if(field==="pairs"){
            const first=page.url()
            await page.getByRole("button",{name:"Открыть пару",exact:false}).click()
            assert.notEqual(page.url(),first)
          }
        }
        assert.equal(results[reference].daily,n*0.6)
        assert.equal(results[reference].stress,n*0.4)
        await page.locator("#clear").click()
      }
      await page.locator("#clear").click()
      await page.locator("#search").fill(prefix+"0002")
      assert.equal(await page.locator(".item").count(),1)
      await page.locator(".candidate summary").last().click()
      assert.equal(await page.locator(".candidate details[open] pre").count(),1)
      await page.locator("#search").fill("zzz9870zzz")
      assert.equal(await page.locator(".item").count(),0)
      await page.locator("#clear").click()
      assert.equal(await page.locator(".item").count(),n)
      assert.deepEqual(errors,[])
      assert.deepEqual(external,[])
      checks.push({width,n,filters:filters.length,results,external:external.length,errors:errors.length})
      if(process.argv.includes("--screens")){
        const dest=path.join(root,"build/dialogue135/preview")
        fs.mkdirSync(dest,{recursive:true})
        await page.screenshot({path:path.join(dest,(preview?"dev":"pilot")+width+".png")})
      }
      await context.close()
    }
    const report={version:browser.version(),sha256:createHash("sha256").update(fs.readFileSync(local)).digest("hex"),checks}
    if(process.argv.includes("--save-qa") && !preview){
      fs.writeFileSync(path.join(__dirname,"results","view_checks.json"),JSON.stringify(report,null,2)+"\n",{flag:"wx"})
    }
    console.log(JSON.stringify(report))
  }finally{await browser.close()}
}
check().catch(e=>{console.error(e);process.exitCode=1})
