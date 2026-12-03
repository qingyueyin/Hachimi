package com.qing.hachimi.data.api

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/**
 * 钉住 LoginApi 的 deviceId 编码与 android.util.Base64.DEFAULT 的字节级等价。
 *
 * 这段编码错一个字节，线上表现就是「扫码成功但没登录上」，极难排查。
 * 谁把 androidCompatibleBase64 换成 NO_WRAP / CRLF，或把换行宽度从 76 改成 64，
 * 下面的断言就会红。
 *
 * 期望常量全部由 Python 的 base64.encodebytes（RFC 2045：标准字母表、保留 padding、
 * 每 76 字符插入 \n）独立推导，没有调用被测实现生成。复核命令：
 *   python -c "import base64; print(repr(base64.encodebytes(b'Hello').decode().strip()))"
 */
class LoginApiDeviceIdTest {

    private val api = LoginApi(NeteaseApi(OkHttpClient()))

    // 输入 b'Hello'（5 字节 → 8 个 base64 字符，不足 76 不换行）
    private val expectedShort = "SGVsbG8="

    // 输入 b'A' * 57（base64 恰好 76 字符，单行结束，trim 后没有尾换行）
    private val expected57Bytes =
        "QUFBQUFBQUFBQUFBQUFB" +
            "QUFBQUFBQUFBQUFBQUFB" +
            "QUFBQUFBQUFBQUFBQUFB" +
            "QUFBQUFBQUFBQUFB"

    // 输入 b'A' * 58（76 字符 + '\n' + "QQ=="）
    private val expected58Bytes = expected57Bytes + "\nQQ=="

    // 输入 bytes([0xFB, 0xFF, 0xBF, 0x00])，覆盖 '+'、'/' 与 '=' padding
    private val expectedSpecialChars = "+/+/AA=="

    // 输入 "中文测试".encode('utf-8')（12 字节）
    private val expectedUtf8 = "5Lit5paH5rWL6K+V"

    @Test
    fun `短输入不换行`() {
        assertEquals(expectedShort, api.androidCompatibleBase64("Hello".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun `57 字节恰好一行且无尾换行`() {
        val input = ByteArray(57) { 'A'.code.toByte() }

        assertEquals(expected57Bytes, api.androidCompatibleBase64(input))
    }

    @Test
    fun `58 字节在 76 字符处换行`() {
        val input = ByteArray(58) { 'A'.code.toByte() }

        val encoded = api.androidCompatibleBase64(input)

        assertEquals(expected58Bytes, encoded)
        assertEquals(76, encoded.indexOf('\n'))
    }

    @Test
    fun `保留加号斜杠与等号 padding`() {
        val input = byteArrayOf(0xFB.toByte(), 0xFF.toByte(), 0xBF.toByte(), 0x00)

        assertEquals(expectedSpecialChars, api.androidCompatibleBase64(input))
    }

    @Test
    fun `UTF-8 多字节字符按原始字节编码`() {
        assertEquals(expectedUtf8, api.androidCompatibleBase64("中文测试".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun `encodeDeviceId 与 android DEFAULT 输出一致`() {
        val deviceId = "0123456789abcdef0123456789abcdef"
        // 推导（xorKey 取自 LoginApi.kt 源码常量，这里不复述；源码里的 \$ 是 Kotlin 转义，
        // 实际 key 不含反斜杠）：
        //   chr(ord(c) ^ ord(key[i % len(key)])) → UTF-8 → MD5
        //   → base64.encodebytes(digest).decode().strip() 得到 digest 的 base64
        //   → base64.encodebytes(f"{deviceId} {digest_b64}".encode()).decode().strip()
        // 该 deviceId 拼出的原文是 32 + 1 + 24 = 57 字节，恰好 76 字符，不换行。
        val expected = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWYgbDUvcmMxbmgwUXYzQjJqZkt4blppUT09"

        assertEquals(expected, api.encodeDeviceId(deviceId))
    }

    @Test
    fun `encodeDeviceId 去掉换行后是 deviceId 加 digest 的 base64`() {
        val deviceId = "0123456789abcdef0123456789abcdef"

        // encodeDeviceId 的外层也是一次 base64，先解码回 "<deviceId> <digest 的 base64>"。
        val decoded = String(Base64.getMimeDecoder().decode(api.encodeDeviceId(deviceId)), Charsets.UTF_8)

        assertTrue(decoded.startsWith("$deviceId "))
        val digestPart = decoded.removePrefix("$deviceId ")
        assertEquals(24, digestPart.length)
        assertTrue(digestPart.matches(Regex("^[A-Za-z0-9+/]{22}==$")))
    }
}
