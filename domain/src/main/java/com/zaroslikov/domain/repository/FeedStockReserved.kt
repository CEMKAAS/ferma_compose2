package com.zaroslikov.domain.repository

class FeedStockReserved(val title: String) :
    IllegalStateException("Часть «$title» зарезервирована на корм. Уменьшите количество.")
