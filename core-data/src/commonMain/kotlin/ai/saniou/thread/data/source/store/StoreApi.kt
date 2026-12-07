package ai.saniou.thread.data.source.store

import ai.saniou.thread.network.SaniouResult
import de.jensklingenberg.ktorfit.http.GET
import de.jensklingenberg.ktorfit.http.Header
import de.jensklingenberg.ktorfit.http.Path
import de.jensklingenberg.ktorfit.http.Query

/**
 * LD士多的匿名可读路由。
 *
 * 每条路径都对着参考客户端 `CFluxDo/lib/services/ld_store/ld_store_shop_service.dart`：
 * - `GET /api/shop/categories`（`:96`）
 * - `GET /api/shop/products`（`:104`，参数 page/pageSize/categoryId/search/sortBy/sortOrder/inStock）
 * - `GET /api/shop/products/{id}`（`:140`）
 * - `GET /api/shop/products/{id}/external-link`（`:158`）
 *
 * 商城用的是**独立**的 HTTP 客户端：不带论坛 cookie，不带 CSRF，凭据只走
 * `Authorization: Bearer`。所以这里显式声明 `Accept`，鉴权头由调用方按需注入。
 */
interface StoreApi {

    @GET("api/shop/categories")
    suspend fun categories(
        @Header("Accept") accept: String = "application/json",
    ): SaniouResult<StoreEnvelope<StoreCategoriesPayload>>

    @GET("api/shop/products")
    suspend fun products(
        @Query("page") page: Int,
        @Query("pageSize") pageSize: Int,
        @Query("categoryId") categoryId: String? = null,
        @Query("search") search: String? = null,
        @Query("sortBy") sortBy: String? = null,
        @Query("sortOrder") sortOrder: String? = null,
        @Query("inStock") inStock: Boolean? = null,
        @Header("Accept") accept: String = "application/json",
    ): SaniouResult<StoreEnvelope<StoreProductsPayload>>

    @GET("api/shop/products/{id}")
    suspend fun product(
        @Path("id") id: String,
        @Header("Accept") accept: String = "application/json",
    ): SaniouResult<StoreEnvelope<StoreProductPayload>>

    @GET("api/shop/products/{id}/external-link")
    suspend fun externalLink(
        @Path("id") id: String,
        @Header("Accept") accept: String = "application/json",
    ): SaniouResult<StoreEnvelope<StoreExternalLinkPayload>>
}
