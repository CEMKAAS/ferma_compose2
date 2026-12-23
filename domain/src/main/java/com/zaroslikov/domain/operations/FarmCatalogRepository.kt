package com.zaroslikov.domain.operations

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix

data class FarmCatalogItem(val title: String, val suffix: Suffix, val origin: ProductOrigin)

interface FarmCatalogRepository {
    suspend fun catalog(projectId: Long): List<FarmCatalogItem>
}
