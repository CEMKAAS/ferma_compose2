"""Стратифицированный кластерный бутстрэп для парных сравнений намерений.

score возвращает n, correct, accuracy, macro_precision, macro_recall, macro_f1,
classes (по CODES), confusion (строки истины, столбцы прогноза по CODES).
В classes для каждого кода есть support, tp, fp, fn, tn, precision, recall,
f1, accuracy (один против остальных). На обоих уровнях ci95 связывает имя
каждой доли с интервалом {low, high, defined}. В остальных методах ci95 —
один такой интервал для единственной доли или разности:
paired → n, delta (после минус до), fixed, broken, both_wrong, both_correct, ci95;
whole → n, correct, accuracy, ci95; rate → n, hits, rate, ci95.

При нулевом знаменателе доля равна None. Интервал использует только defined
определённых повторов, без них обе границы равны None. Макросредние в исходном
срезе и каждом повторе учитывают классы с положительной поддержкой именно там,
при отсутствии прогнозов такого класса в среднее входит нулевая точность.
"""
import numpy as np

from study import CODES, require


_CODE = {name: i for i, name in enumerate(CODES)}


def _divide(num, den):
    return np.divide(num, den, out=np.full(np.shape(num), np.nan), where=den != 0)


def _measure(values):
    # Нулевой столбец всегда содержит исходное наблюдение, без перевзвешивания.
    point = float(values[0]) if np.isfinite(values[0]) else None
    valid = values[1:][np.isfinite(values[1:])]
    low, high = (np.percentile(valid, [2.5, 97.5], method="linear").tolist()
                 if valid.size else (None, None))
    return point, dict(low=low, high=high, defined=valid.size)


def _metrics(**series):
    result = {"ci95": {}}
    for name, values in series.items():
        result[name], result["ci95"][name] = _measure(values)
    return result


class Bootstrap:
    """Одна матрица кратностей для всех срезов, прогнозов и пар моделей."""

    def __init__(self, rows, repeats=10000, seed=1332):
        require(repeats > 0, "Нужно хотя бы одно повторение")
        self.ids = [r["id"] for r in rows]
        require(len(self.ids) == len(set(self.ids)), "Повтор id")
        self.truth = self._encode([r["intent"] for r in rows])
        groups, strata = {}, {}
        self.dialogues = {}
        self.group = np.empty(len(rows), dtype=np.intp)
        for i, row in enumerate(rows):
            dialog = row["dialogue_id"]
            key = ("single", row["id"]) if dialog is None else ("dialogue", dialog)
            if key not in groups:
                groups[key] = (len(groups), row["author"], row["part"])
                strata.setdefault(row["author"], []).append(len(groups) - 1)
            g, author, part = groups[key]
            require((author, part) == (row["author"], row["part"]), "Диалог в разных стратах")
            self.group[i] = g
            if dialog is not None:
                self.dialogues.setdefault(g, []).append(i)

        rng = np.random.default_rng(seed)
        dtype = np.min_scalar_type(len(groups))
        self.weights = np.ones((len(groups), repeats + 1), dtype=dtype)
        for members in strata.values():
            count = len(members)
            probs = np.full(count, 1.0 / count)
            # Порции ограничивают размер временного массива int64.
            for start in range(1, repeats + 1, 512):
                size = min(512, repeats + 1 - start)
                self.weights[members, start:start + size] = rng.multinomial(count, probs, size).T

    def _encode(self, pred):
        require(len(pred) == len(self.ids), "Неверное число прогнозов")
        return np.array([_CODE[c] for c in pred], dtype=np.intp)

    def _indices(self, indices):
        idx = np.array(indices, dtype=np.intp)
        require(idx.ndim == 1 and np.all((idx >= 0) & (idx < len(self.ids)))
                and len(np.unique(idx)) == len(idx), "Недопустимый срез")
        return idx

    def _count(self, groups):
        # Повторные номера групп здесь нужны: каждый ход даёт вклад в метрику.
        return self.weights[groups].sum(axis=0, dtype=np.int64)

    def score(self, pred, indices):
        idx = self._indices(indices)
        truth, guess, groups = self.truth[idx], self._encode(pred)[idx], self.group[idx]
        k = len(CODES)
        matrix = np.bincount(k * truth + guess, minlength=k * k).reshape(k, k)
        match = truth == guess
        tp = np.stack([self._count(groups[match & (truth == c)]) for c in range(k)])
        fp = np.stack([self._count(groups[~match & (guess == c)]) for c in range(k)])
        fn = np.stack([self._count(groups[~match & (truth == c)]) for c in range(k)])
        support = tp + fn
        total, correct = support.sum(axis=0), tp.sum(axis=0)
        tn = total - support - fp
        precision = _divide(tp, tp + fp)
        recall = _divide(tp, support)
        f1 = _divide(2 * tp, 2 * tp + fp + fn)
        accuracy = _divide(tp + tn, total)
        classes = {}
        for c, name in enumerate(CODES):
            classes[name] = dict(
                support=int(support[c, 0]), tp=int(tp[c, 0]), fp=int(fp[c, 0]),
                fn=int(fn[c, 0]), tn=int(tn[c, 0]),
                **_metrics(precision=precision[c], recall=recall[c], f1=f1[c], accuracy=accuracy[c]))

        active = support > 0
        denominator = active.sum(axis=0)

        def macro(values):
            return _divide(np.nansum(values, axis=0, where=active), denominator)

        return dict(n=len(idx), correct=int(correct[0]), confusion=matrix.tolist(), classes=classes,
                    **_metrics(accuracy=_divide(correct, total), macro_precision=macro(precision),
                               macro_recall=macro(recall), macro_f1=macro(f1)))

    def paired(self, before, after, indices):
        idx = self._indices(indices)
        old = self._encode(before)[idx] == self.truth[idx]
        new = self._encode(after)[idx] == self.truth[idx]
        fixed, broken = idx[new & ~old], idx[old & ~new]
        difference = self._count(self.group[fixed]) - self._count(self.group[broken])
        delta, ci95 = _measure(_divide(difference, self._count(self.group[idx])))
        return dict(n=len(idx), delta=delta, ci95=ci95, both_correct=int((old & new).sum()),
                    fixed=[self.ids[i] for i in fixed], broken=[self.ids[i] for i in broken],
                    both_wrong=[self.ids[i] for i in idx[~old & ~new]])

    def whole(self, pred, indices):
        """Любой выбранный ход включает все ходы его диалога. Одиночки исключены."""
        selected = np.unique(self.group[self._indices(indices)])
        groups = [g for g in selected if g in self.dialogues]
        match = self.truth == self._encode(pred)
        hits = [g for g in groups if match[self.dialogues[g]].all()]
        accuracy, ci95 = _measure(_divide(self._count(hits), self._count(groups)))
        return dict(n=len(groups), correct=len(hits), accuracy=accuracy, ci95=ci95)

    def rate(self, hit_indices, denominator_indices):
        hits, idx = self._indices(hit_indices), self._indices(denominator_indices)
        require(np.isin(hits, idx).all(), "Числитель выходит за пределы среза")
        rate, ci95 = _measure(_divide(self._count(self.group[hits]), self._count(self.group[idx])))
        return dict(n=len(idx), hits=len(hits), rate=rate, ci95=ci95)
