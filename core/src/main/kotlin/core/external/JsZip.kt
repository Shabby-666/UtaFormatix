package core.external

import org.khronos.webgl.Uint8Array
import kotlin.js.Promise

@JsModule("jszip")
@JsNonModule
external class JsZip {
    fun loadAsync(data: dynamic): Promise<JsZip>

    fun file(name: String): JsZipObject?

    fun file(
        name: String,
        data: dynamic,
    ): JsZip

    fun generateAsync(option: JsZipOption): Promise<dynamic>
}

@JsName("ZipObject")
external class JsZipObject {
    fun async(type: String): Promise<Any>
}

@JsName("Option")
external class JsZipOption {
    var type: String
    var mimeType: String = definedExternally
}

@JsModule("fzstd")
@JsNonModule
external object Fzstd {
    fun decompress(data: Uint8Array): Uint8Array
}
