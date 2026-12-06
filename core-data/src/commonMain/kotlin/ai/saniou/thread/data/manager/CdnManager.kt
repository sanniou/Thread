package ai.saniou.thread.data.manager

import ai.saniou.thread.data.network.CdnPolicy
import ai.saniou.thread.data.network.CdnPolicyProvider
import ai.saniou.thread.data.source.nmb.remote.NmbXdApi
import ai.saniou.thread.network.SaniouResult
import ai.saniou.thread.data.source.nmb.remote.dto.CdnPath
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.service.ImageUrlResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * NMB 图片 CDN 管理器。
 *
 * 参考客户端（TiebaLite / NMB 官方）把接口返回的镜像主机作为图片域名；这会把每张图片
 * 的请求交给第三方，因此是否使用镜像是用户的隐私选择：
 * - 未同意时永远使用官方主机 [OFFICIAL_BASE]；
 * - 同意后按接口返回的 `rate` 选择权重最高的镜像；
 * - 用户显式指定的主机（[CdnPolicy.nmbOverrideBase]）优先于自动选择。
 *
 * [reloadPolicy] 是唯一的决策入口：设置页保存后调用它，下一次 `buildImageUrl` 就使用新
 * 主机，无需重启。管理器不自己读写设置仓库，避免出现第二份真相。
 */
class CdnManager(
    private val nmbXdApi: NmbXdApi,
    private val policyProvider: CdnPolicyProvider = CdnPolicyProvider.OfficialOnly,
) : ImageUrlResolver {

    /** 官方图片主机：未同意镜像时的唯一选择。 */
    private val defaultCdnUrl = OFFICIAL_BASE

    // 当前使用的CDN地址
    private val _currentCdnUrl = MutableStateFlow(defaultCdnUrl)
    val currentCdnUrl: StateFlow<String> = _currentCdnUrl.asStateFlow()

    // 所有可用的CDN地址
    private val _availableCdnPaths = MutableStateFlow<List<CdnPath>>(emptyList())
    val availableCdnPaths: StateFlow<List<CdnPath>> = _availableCdnPaths.asStateFlow()

    // 初始化状态
    private val _initialized = MutableStateFlow(false)
    val initialized: StateFlow<Boolean> = _initialized.asStateFlow()

    /**
     * 初始化CDN地址
     *
     * @return 是否初始化成功
     */
    override suspend fun initialize(): Boolean {
        if (_initialized.value) {
            return true
        }

        return try {
            when (val response = nmbXdApi.getCdnPath()) {
                is SaniouResult.Success -> {
                    val cdnPaths = response.data
                    if (cdnPaths.isNotEmpty()) {
                        _availableCdnPaths.value = cdnPaths
                        reloadPolicy()
                        _initialized.value = true
                        true
                    } else {
                        // 如果没有获取到CDN地址，使用默认地址
                        reloadPolicy()
                        _initialized.value = true
                        false
                    }
                }

                else -> {
                    // 如果请求失败，使用默认地址
                    reloadPolicy()
                    _initialized.value = true
                    false
                }
            }
        } catch (e: Exception) {
            // 发生异常时，使用默认地址
            reloadPolicy()
            _initialized.value = true
            false
        }
    }

    /**
     * 重新读取策略并应用。保存同意状态 / 选择 / 自定义地址之后调用。
     *
     * 返回值就是本次生效的策略，让调用方能把「已保存」和「已生效」区分开。
     */
    suspend fun reloadPolicy(): CdnPolicy {
        val policy = runCatching { policyProvider.current() }.getOrElse { CdnPolicy.OfficialOnly }
        val base = policy.nmbOverrideBase?.takeIf(::isUsableBase)
            ?: if (policy.mirrorsConsented) {
                _availableCdnPaths.value.maxByOrNull { it.rate }?.url?.takeIf(::isUsableBase)
                    ?: OFFICIAL_BASE
            } else {
                OFFICIAL_BASE
            }
        _currentCdnUrl.value = base
        return policy
    }

    /**
     * 直接应用一个主机（来自设置页的显式选择）。只接受 https 绝对地址；返回是否生效。
     * 持久化由调用方负责，管理器只负责立刻生效。
     */
    fun selectBase(url: String): Boolean {
        val trimmed = url.trim().removeSuffix("/")
        if (!isUsableBase(trimmed)) return false
        _currentCdnUrl.value = trimmed
        return true
    }

    /** 当前可用镜像（接口返回的真实列表），未初始化时为空。 */
    fun availableMirrors(): List<CdnPath> = _availableCdnPaths.value

    private fun isUsableBase(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) &&
            url.length > "https://".length &&
            url.none(Char::isWhitespace) &&
            !url.substringAfter("https://").contains('/')

    /**
     * 获取当前CDN地址
     */
    fun getCurrentCdnUrl(): String {
        return _currentCdnUrl.value
    }

    /**
     * 切换到下一个CDN地址
     *
     * @return 切换后的CDN地址
     */
    fun switchToNextCdn(): String {
        val cdnPaths = _availableCdnPaths.value
        if (cdnPaths.size <= 1) {
            return _currentCdnUrl.value
        }

        val currentIndex = cdnPaths.indexOfFirst { it.url == _currentCdnUrl.value }
        val nextIndex =
            if (currentIndex == -1 || currentIndex == cdnPaths.size - 1) 0 else currentIndex + 1

        _currentCdnUrl.value = cdnPaths[nextIndex].url
        return _currentCdnUrl.value
    }

    /**
     * 构建完整的图片URL
     *
     * @param imgPath 图片路径
     * @param ext 图片扩展名
     * @param isThumb 是否为缩略图
     * @return 完整的图片URL
     */
    fun buildImageUrl(imgPath: String, ext: String, isThumb: Boolean = true): String {
        val cdnUrl = _currentCdnUrl.value.removeSuffix("/")
        val path = if (isThumb) "thumb" else "image"
        return "$cdnUrl/$path/$imgPath$ext"
    }

    companion object {
        /** NMB 官方图片主机；镜像未获同意时使用。 */
        const val OFFICIAL_BASE: String = "https://image.nmb.best"
    }

    override fun resolveOriginal(image: Image): String {
        if (image.originalUrl.startsWith("http://") || image.originalUrl.startsWith("https://")) {
            return image.originalUrl
        }
        return buildImageUrl(
            imgPath = image.originalUrl,
            ext = image.extension.orEmpty(),
            isThumb = false,
        )
    }
}
