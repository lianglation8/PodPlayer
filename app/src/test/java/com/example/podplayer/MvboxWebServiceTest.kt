package com.example.podplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// ✅ “网站”功能的纯逻辑单元测试（JVM 本地运行，不依赖网络）：
//    作品空间地址解析、音频直链拼接与接口 JSON 解析，与 Windows 版 MvboxWebService 的行为保持一致。
class MvboxWebServiceTest {

    // ---------- 地址解析 ----------

    @Test
    fun parseSpaceUrl_acceptsFullHttpsUrl() {
        val space = MvboxWebService.parseSpaceUrl("https://space.mvbox.cn/12345/fc/")
        assertEquals(MvboxWebService.SpaceUrl("12345", "fc"), space)
    }

    @Test
    fun parseSpaceUrl_acceptsUrlWithoutSchemeAndTrailingSlash() {
        val space = MvboxWebService.parseSpaceUrl("  space.mvbox.cn/12345/yc  ")
        assertEquals(MvboxWebService.SpaceUrl("12345", "yc"), space)
    }

    @Test
    fun parseSpaceUrl_acceptsWwwHostUppercaseTypeAndQuery() {
        val space = MvboxWebService.parseSpaceUrl("http://WWW.space.mvbox.cn/12345/BZ/?from=share")
        assertEquals(MvboxWebService.SpaceUrl("12345", "bz"), space)
    }

    @Test
    fun parseSpaceUrl_rejectsOtherHosts() {
        assertNull(MvboxWebService.parseSpaceUrl("https://example.com/12345/fc/"))
        assertNull(MvboxWebService.parseSpaceUrl("https://space.mvbox.cn.evil.com/12345/fc/"))
        assertNull(MvboxWebService.parseSpaceUrl("https://example.com/space.mvbox.cn/12345/fc/"))
    }

    @Test
    fun parseSpaceUrl_rejectsNonDigitUserId() {
        assertNull(MvboxWebService.parseSpaceUrl("https://space.mvbox.cn/abc/fc/"))
    }

    @Test
    fun parseSpaceUrl_rejectsUnsupportedOrMissingType() {
        assertNull(MvboxWebService.parseSpaceUrl("https://space.mvbox.cn/12345/xx/"))
        assertNull(MvboxWebService.parseSpaceUrl("https://space.mvbox.cn/12345/"))
        assertNull(MvboxWebService.parseSpaceUrl("https://space.mvbox.cn/"))
    }

    @Test
    fun parseSpaceUrl_rejectsBlankOrMalformedInput() {
        assertNull(MvboxWebService.parseSpaceUrl(""))
        assertNull(MvboxWebService.parseSpaceUrl("   "))
        assertNull(MvboxWebService.parseSpaceUrl(null))
        assertNull(MvboxWebService.parseSpaceUrl("随便输入的文字"))
        assertNull(MvboxWebService.parseSpaceUrl("https://space.mvbox.cn/12345/fc/作品"))
    }

    @Test
    fun canonicalUrl_normalizesToHttpsWithoutWww() {
        assertEquals(
            "https://space.mvbox.cn/12345/fc/",
            MvboxWebService.canonicalUrl("www.space.mvbox.cn/12345/FC")
        )
        assertNull(MvboxWebService.canonicalUrl("not a url"))
    }

    // ---------- 音频直链拼接 ----------

    @Test
    fun buildMediaUrl_absoluteHttpIsUpgradedToHttps() {
        assertEquals(
            "https://cdn.example.com/a/b.mp3",
            MvboxWebService.buildMediaUrl("https://other.example.com/", "http://cdn.example.com/a/b.mp3")
        )
    }

    @Test
    fun buildMediaUrl_absoluteHttpsKeptAsIs() {
        assertEquals(
            "https://cdn.example.com/a/b.mp3?x=1",
            MvboxWebService.buildMediaUrl(null, "https://cdn.example.com/a/b.mp3?x=1")
        )
    }

    @Test
    fun buildMediaUrl_relativePathJoinsUploadDomain() {
        assertEquals(
            "https://chuangshicdn.data.mvbox.cn/user1/song.mp3",
            MvboxWebService.buildMediaUrl("https://chuangshicdn.data.mvbox.cn/", "user1/song.mp3")
        )
        // 基址不带末尾斜杠：按 RFC 3986 规则相对路径替换最后一段
        assertEquals(
            "https://cdn.example.com/song.mp3",
            MvboxWebService.buildMediaUrl("https://cdn.example.com/sub", "song.mp3")
        )
    }

    @Test
    fun buildMediaUrl_rootRelativePathUsesDomainRoot() {
        val rootRelative = "/song.mp3"
        assertEquals(
            "https://cdn.example.com/song.mp3",
            MvboxWebService.buildMediaUrl("https://cdn.example.com/sub/", rootRelative)
        )
    }

    @Test
    fun buildMediaUrl_missingUploadDomainFallsBackToDefaultCdn() {
        assertEquals(
            "https://chuangshicdn.data.mvbox.cn/song.mp3",
            MvboxWebService.buildMediaUrl("", "song.mp3")
        )
        assertEquals(
            "https://chuangshicdn.data.mvbox.cn/song.mp3",
            MvboxWebService.buildMediaUrl("not a domain", "song.mp3")
        )
    }

    @Test
    fun buildMediaUrl_protocolRelativeUrlGetsHttps() {
        val protocolRelative = "//cdn.example.com/song.mp3"
        assertEquals(
            "https://cdn.example.com/song.mp3",
            MvboxWebService.buildMediaUrl(null, protocolRelative)
        )
    }

    @Test
    fun buildMediaUrl_emptyFileUrlReturnsEmpty() {
        assertEquals("", MvboxWebService.buildMediaUrl("https://cdn.example.com/", "   "))
    }

    // 注：parsePage 依赖 org.json，在 JVM 单元测试中为 Android SDK 桩实现，故不在此覆盖；
    //    其字段映射与 Windows 版 MvboxWebService 保持一致，由真机运行验证。

}
