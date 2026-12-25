package core.external

import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Uint8Array
import kotlin.js.Promise

@JsName("crypto")
external object WebCrypto {
    val subtle: SubtleCrypto
}

external interface SubtleCrypto {
    fun importKey(
        format: String,
        keyData: Uint8Array,
        algorithm: dynamic,
        extractable: Boolean,
        keyUsages: Array<String>,
    ): Promise<dynamic>

    fun deriveBits(
        algorithm: dynamic,
        baseKey: dynamic,
        length: Int,
    ): Promise<ArrayBuffer>

    fun sign(
        algorithm: dynamic,
        key: dynamic,
        data: Uint8Array,
    ): Promise<ArrayBuffer>

    fun encrypt(
        algorithm: dynamic,
        key: dynamic,
        data: Uint8Array,
    ): Promise<ArrayBuffer>
}
