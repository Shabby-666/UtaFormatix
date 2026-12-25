package core.io

import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get

/** Compact MS-NRBF reader/writer used by the XStudio .svip format. */
internal sealed class NrbfNode {
    object Null : NrbfNode()

    data class Primitive(
        val type: Int,
        val value: Any,
    ) : NrbfNode()

    data class Text(
        val value: String,
    ) : NrbfNode()

    data class Bytes(
        val value: ByteArray,
    ) : NrbfNode() {
        override fun equals(other: Any?): Boolean = other is Bytes && value.contentEquals(other.value)

        override fun hashCode(): Int = value.contentHashCode()
    }

    data class Obj(
        val className: String,
        val fields: Map<String, NrbfNode> = emptyMap(),
    ) : NrbfNode()

    data class Arr(
        val items: List<NrbfNode>,
    ) : NrbfNode()

    fun field(name: String): NrbfNode? = (this as? Obj)?.fields?.get(name)

    fun intField(name: String): Int = ((field(name) as? Primitive)?.value as? Number)?.toInt() ?: 0

    fun longField(name: String): Long = ((field(name) as? Primitive)?.value as? Number)?.toLong() ?: 0L

    fun doubleField(name: String): Double = ((field(name) as? Primitive)?.value as? Number)?.toDouble() ?: 0.0

    fun boolField(name: String): Boolean = (field(name) as? Primitive)?.value as? Boolean ?: false

    fun stringField(name: String): String = (field(name) as? Text)?.value ?: ""

    fun objField(name: String): Obj? = field(name) as? Obj

    fun arrayField(name: String): List<NrbfNode> = (field(name) as? Arr)?.items ?: listOf()

    fun bytesField(name: String): ByteArray = (field(name) as? Bytes)?.value ?: byteArrayOf()
}

internal sealed class NrbfType {
    object TString : NrbfType()

    object TBool : NrbfType()

    object TInt32 : NrbfType()

    object TSingle : NrbfType()

    object TDouble : NrbfType()

    data class TClass(
        val className: String,
        val libraryId: Int,
        val genericParameter: String? = null,
    ) : NrbfType()

    data class TBytes(
        val libraryId: Int,
    ) : NrbfType()

    data class TArray(
        val elementClassName: String,
        val libraryId: Int,
    ) : NrbfType()

    fun binaryType(): Int =
        when (this) {
            is TString -> 1
            is TBool, is TInt32, is TSingle, is TDouble -> 0
            is TClass -> 4
            is TBytes -> 7
            is TArray -> 4
        }

    fun primitiveType(): Int =
        when (this) {
            is TBool -> 1
            is TInt32 -> 8
            is TSingle -> 11
            is TDouble -> 6
            else -> 0
        }
}

internal data class NrbfFieldDef(
    val name: String,
    val type: NrbfType,
    val order: Int,
)

internal data class NrbfClassDef(
    val className: String,
    val libraryId: Int,
    val fields: List<NrbfFieldDef>,
)

internal data class NrbfInstance(
    val className: String,
    val fields: Map<String, Any?>,
)

private class NrbfOutput {
    val data = mutableListOf<Byte>()

    fun byte(value: Int) {
        data.add((value and 0xFF).toByte())
    }

    fun int32(value: Int) {
        for (shift in 0 until 32 step 8) byte((value ushr shift) and 0xFF)
    }

    fun int64(value: Long) {
        for (shift in 0 until 64 step 8) byte(((value ushr shift) and 0xFF).toInt())
    }

    fun float32(value: Float) = int32(value.toBits())

    fun float64(value: Double) = int64(value.toBits())

    fun lengthPrefixedString(value: String) {
        var length = value.encodeToByteArray().size
        while (length > 0x7F) {
            byte((length and 0x7F) or 0x80)
            length = length ushr 7
        }
        byte(length)
        value.encodeToByteArray().forEach { byte(it.toInt()) }
    }

    fun toUint8Array(): Uint8Array = Uint8Array(data.toTypedArray())
}

private class NrbfInput(
    private val bytes: ByteArray,
) {
    var index = 0
        private set

    val isAtEnd: Boolean get() = index >= bytes.size

    fun byte(): Int = bytes[index++].toInt() and 0xFF

    fun int32(): Int {
        var result = 0
        for (shift in 0 until 32 step 8) result = result or (byte() shl shift)
        return result
    }

    fun int64(): Long {
        var result = 0L
        for (shift in 0 until 64 step 8) result = result or (byte().toLong() shl shift)
        return result
    }

    fun float32(): Float = Float.fromBits(int32())

    fun float64(): Double = Double.fromBits(int64())

    fun lengthPrefixedString(): String {
        var length = 0
        var shift = 0
        while (shift < 35) {
            val b = byte()
            length = length or ((b and 0x7F) shl shift)
            shift += 7
            if (b and 0x80 == 0) break
        }
        val result = bytes.copyOfRange(index, index + length).decodeToString()
        index += length
        return result
    }

    fun skip(count: Int) {
        index += count
    }
}

private data class ClassMetadata(
    val objectId: Int,
    val className: String,
    val memberNames: List<String>,
    val binaryTypes: List<Int>,
    val additionalInfos: List<Any?>,
)

private data class RawRecord(
    val type: Int,
    val objectId: Int = 0,
    val value: Any? = null,
)

internal object Nrbf {
    private const val HEADER = 0
    private const val CLASS_WITH_ID = 1
    private const val SYSTEM_CLASS_WITH_MEMBERS = 2
    private const val CLASS_WITH_MEMBERS = 3
    private const val SYSTEM_CLASS_WITH_MEMBERS_AND_TYPES = 4
    private const val CLASS_WITH_MEMBERS_AND_TYPES = 5
    private const val BINARY_OBJECT_STRING = 6
    private const val BINARY_ARRAY = 7
    private const val MEMBER_PRIMITIVE_TYPED = 8
    private const val MEMBER_REFERENCE = 9
    private const val OBJECT_NULL = 10
    private const val MESSAGE_END = 11
    private const val BINARY_LIBRARY = 12
    private const val OBJECT_NULL_MULTIPLE_256 = 13
    private const val OBJECT_NULL_MULTIPLE = 14
    private const val ARRAY_SINGLE_PRIMITIVE = 15
    private const val ARRAY_SINGLE_OBJECT = 16
    private const val ARRAY_SINGLE_STRING = 17

    private fun primitiveValue(
        input: NrbfInput,
        primitiveType: Int,
    ): NrbfNode =
        when (primitiveType) {
            1 -> NrbfNode.Primitive(1, input.byte() != 0)
            2, 10 -> NrbfNode.Primitive(primitiveType, input.byte())
            3 -> {
                val first = input.byte()
                val length =
                    when {
                        first and 0x80 == 0 -> 1
                        first and 0xE0 == 0xC0 -> 2
                        first and 0xF0 == 0xE0 -> 3
                        else -> 4
                    }
                if (length == 1) {
                    NrbfNode.Primitive(3, first.toChar())
                } else {
                    input.skip(length - 1)
                    NrbfNode.Primitive(3, '?')
                }
            }
            6 -> NrbfNode.Primitive(6, input.float64())
            7, 14 -> {
                var result = 0
                for (shift in 0 until 16 step 8) result = result or (input.byte() shl shift)
                NrbfNode.Primitive(primitiveType, result)
            }
            8, 15 -> {
                var result = 0
                for (shift in 0 until 32 step 8) result = result or (input.byte() shl shift)
                NrbfNode.Primitive(primitiveType, result)
            }
            9, 12, 13, 16 -> {
                var result = 0L
                for (shift in 0 until 64 step 8) result = result or (input.byte().toLong() shl shift)
                NrbfNode.Primitive(primitiveType, result.toDouble())
            }
            11 -> NrbfNode.Primitive(11, input.float32())
            else -> NrbfNode.Null
        }

    private fun readAdditionalInfo(
        input: NrbfInput,
        binaryType: Int,
    ): Any? =
        when (binaryType) {
            0, 7 -> input.byte()
            1, 2, 5, 6 -> null
            3 -> input.lengthPrefixedString()
            4 -> input.lengthPrefixedString() to input.int32()
            else -> null
        }

    fun parse(data: Uint8Array): Pair<String, NrbfNode> {
        val bytes = ByteArray(data.length) { data[it] }
        val input = NrbfInput(bytes)
        val magicLen = input.byte()
        val magic = bytes.copyOfRange(input.index, input.index + magicLen).decodeToString()
        input.skip(magicLen)
        val versionLen = input.byte()
        val version = bytes.copyOfRange(input.index, input.index + versionLen).decodeToString()
        input.skip(versionLen)
        var rootId = -1
        val classMetadata = mutableMapOf<Int, ClassMetadata>()
        val records = mutableMapOf<Int, RawRecord>()
        while (!input.isAtEnd) {
            val type = input.byte()
            when (type) {
                HEADER -> {
                    rootId = input.int32()
                    input.int32() // header id
                    input.int32() // major
                    input.int32() // minor
                }
                BINARY_LIBRARY -> {
                    input.int32() // library id
                    input.lengthPrefixedString()
                }
                SYSTEM_CLASS_WITH_MEMBERS_AND_TYPES, CLASS_WITH_MEMBERS_AND_TYPES -> {
                    val objectId = input.int32()
                    val className = input.lengthPrefixedString()
                    val memberCount = input.int32()
                    val memberNames = List(memberCount) { input.lengthPrefixedString() }
                    val binaryTypes = List(memberCount) { input.byte() }
                    val additionalInfos = binaryTypes.map { readAdditionalInfo(input, it) }
                    if (type == CLASS_WITH_MEMBERS_AND_TYPES) input.int32() // library id
                    val values = readMemberValues(input, binaryTypes, additionalInfos, classMetadata, memberCount)
                    classMetadata[objectId] =
                        ClassMetadata(objectId, className, memberNames, binaryTypes, additionalInfos)
                    val record = RawRecord(type, objectId, Triple(className, memberNames, values))
                    records[objectId] = record
                }
                SYSTEM_CLASS_WITH_MEMBERS, CLASS_WITH_MEMBERS -> {
                    val objectId = input.int32()
                    val className = input.lengthPrefixedString()
                    val memberCount = input.int32()
                    val memberNames = List(memberCount) { input.lengthPrefixedString() }
                    if (type == CLASS_WITH_MEMBERS) input.int32()
                    val values = List(memberCount) { readUntypedValue(input, classMetadata) }
                    val record = RawRecord(type, objectId, Triple(className, memberNames, values))
                    records[objectId] = record
                }
                CLASS_WITH_ID -> {
                    val objectId = input.int32()
                    val metadataId = input.int32()
                    val metadata = classMetadata[metadataId]
                    val count = metadata?.memberNames?.size ?: 0
                    val values =
                        if (metadata != null) {
                            readMemberValues(
                                input,
                                metadata.binaryTypes,
                                metadata.additionalInfos,
                                classMetadata,
                                count,
                            )
                        } else {
                            List(count) { readUntypedValue(input, classMetadata) }
                        }
                    val record =
                        RawRecord(
                            type,
                            objectId,
                            Triple(
                                metadata?.className ?: "",
                                metadata?.memberNames ?: emptyList(),
                                values,
                            ),
                        )
                    records[objectId] = record
                }
                BINARY_OBJECT_STRING -> {
                    val objectId = input.int32()
                    val value = input.lengthPrefixedString()
                    records[objectId] = RawRecord(type, objectId, value)
                }
                BINARY_ARRAY -> {
                    val objectId = input.int32()
                    val arrayType = input.byte()
                    val rank = input.int32()
                    val lengths = List(rank) { input.int32() }
                    if (arrayType in 3..5) repeat(rank) { input.int32() }
                    val binaryType = input.byte()
                    val info = readAdditionalInfo(input, binaryType)
                    val items = readArrayItems(input, binaryType, info, lengths.firstOrNull() ?: 0)
                    records[objectId] = RawRecord(type, objectId, items)
                }
                ARRAY_SINGLE_PRIMITIVE -> {
                    val objectId = input.int32()
                    val length = input.int32()
                    val primitiveType = input.byte()
                    val items = List(length) { primitiveValue(input, primitiveType) }
                    records[objectId] = RawRecord(type, objectId, items)
                }
                ARRAY_SINGLE_OBJECT, ARRAY_SINGLE_STRING -> {
                    val objectId = input.int32()
                    val length = input.int32()
                    val items = mutableListOf<Any>()
                    var nulls = 0
                    while (items.size < length || nulls > 0) {
                        val item = readRecordOrNull(input, classMetadata)
                        if (item is NullMarker) {
                            repeat(item.count) { items.add(NrbfNode.Null) }
                        } else {
                            items.add(item)
                            if (nulls > 0) nulls--
                        }
                    }
                    records[objectId] = RawRecord(type, objectId, items)
                }
                MEMBER_PRIMITIVE_TYPED -> {
                    val primitiveType = input.byte()
                    primitiveValue(input, primitiveType)
                }
                MEMBER_REFERENCE -> {
                    input.int32()
                }
                OBJECT_NULL -> Unit
                OBJECT_NULL_MULTIPLE_256 -> input.byte()
                OBJECT_NULL_MULTIPLE -> input.int32()
                MESSAGE_END -> break
                else -> throw IllegalArgumentException("Unsupported NRBF record type $type")
            }
        }
        val root = resolveRaw(records[rootId], records, mutableSetOf())
        return magic to (root ?: NrbfNode.Null)
    }

    private data class NullMarker(
        val count: Int,
    )

    private fun readUntypedValue(
        input: NrbfInput,
        classMetadata: Map<Int, ClassMetadata>,
    ): Any =
        if (input.isAtEnd) {
            NrbfNode.Null
        } else {
            when (val value = readRecordOrNull(input, classMetadata)) {
                is NullMarker -> NrbfNode.Null
                else -> value
            }
        }

    private fun readMemberValues(
        input: NrbfInput,
        binaryTypes: List<Int>,
        additionalInfos: List<Any?>,
        classMetadata: Map<Int, ClassMetadata>,
        count: Int,
    ): List<Any> =
        (0 until count).map { index ->
            val type = binaryTypes.getOrNull(index) ?: 0
            if (type == 0) {
                primitiveValue(input, additionalInfos.getOrNull(index) as? Int ?: 8)
            } else {
                readUntypedValue(input, classMetadata)
            }
        }

    private fun readArrayItems(
        input: NrbfInput,
        binaryType: Int,
        info: Any?,
        arrayLength: Int,
    ): List<Any> {
        val items = mutableListOf<Any>()
        when (binaryType) {
            0 -> repeat(arrayLength) { items.add(primitiveValue(input, info as? Int ?: 8)) }
            1 -> repeat(arrayLength) { items.add(NrbfNode.Text(input.lengthPrefixedString())) }
            else -> {
                var remaining = arrayLength
                while (remaining > 0) {
                    val value = readRecordOrNull(input, emptyMap())
                    if (value is NullMarker) {
                        repeat(minOf(value.count, remaining)) { items.add(NrbfNode.Null) }
                        remaining -= value.count
                    } else {
                        items.add(value)
                        remaining--
                    }
                }
            }
        }
        return items
    }

    private fun readRecordOrNull(
        input: NrbfInput,
        classMetadata: Map<Int, ClassMetadata>,
    ): Any {
        val type = input.byte()
        return when (type) {
            MEMBER_REFERENCE -> NrbfNode.Primitive(9, input.int32())
            OBJECT_NULL -> NullMarker(1)
            OBJECT_NULL_MULTIPLE_256 -> NullMarker(input.byte())
            OBJECT_NULL_MULTIPLE -> NullMarker(input.int32())
            MEMBER_PRIMITIVE_TYPED -> {
                val primitiveType = input.byte()
                primitiveValue(input, primitiveType)
            }
            BINARY_OBJECT_STRING -> {
                input.int32()
                NrbfNode.Text(input.lengthPrefixedString())
            }
            else -> throw IllegalArgumentException("Unsupported NRBF value record $type")
        }
    }

    private fun resolveRaw(
        record: RawRecord?,
        records: Map<Int, RawRecord>,
        visiting: MutableSet<Int>,
    ): NrbfNode? {
        if (record == null) return null
        if (record.objectId != 0 && !visiting.add(record.objectId)) return null
        val result =
            when (record.type) {
                BINARY_OBJECT_STRING -> NrbfNode.Text(record.value as String)
                ARRAY_SINGLE_PRIMITIVE, ARRAY_SINGLE_OBJECT, ARRAY_SINGLE_STRING, BINARY_ARRAY ->
                    NrbfNode.Arr((record.value as List<*>).mapNotNull { resolveItem(it, records, visiting) })
                SYSTEM_CLASS_WITH_MEMBERS, CLASS_WITH_MEMBERS,
                SYSTEM_CLASS_WITH_MEMBERS_AND_TYPES, CLASS_WITH_MEMBERS_AND_TYPES, CLASS_WITH_ID,
                -> {
                    val (className, names, values) = record.value as Triple<*, *, *>
                    val fields = linkedMapOf<String, NrbfNode>()
                    @Suppress("UNCHECKED_CAST")
                    (names as List<String>).zip(values as List<*>).forEach { (name, value) ->
                        fields[name] = resolveItem(value, records, visiting) ?: NrbfNode.Null
                    }
                    NrbfNode.Obj(className as String, fields)
                }
                else -> null
            }
        if (record.objectId != 0) visiting.remove(record.objectId)
        return result
    }

    private fun resolveItem(
        value: Any?,
        records: Map<Int, RawRecord>,
        visiting: MutableSet<Int>,
    ): NrbfNode? =
        when (value) {
            null -> NrbfNode.Null
            is NrbfNode.Primitive -> {
                val id = (value.value as? Number)?.toInt() ?: return value
                if (value.type == 9 && records.containsKey(id)) {
                    resolveRaw(records[id], records, visiting)
                } else {
                    value
                }
            }
            is NrbfNode -> value
            is Int -> resolveRaw(records[value], records, visiting)
            else -> null
        }

    fun write(
        magic: String,
        version: String,
        definitions: List<NrbfClassDef>,
        root: NrbfInstance,
    ): ByteArray {
        val output = NrbfOutput()
        output.lengthPrefixedString(magic)
        output.lengthPrefixedString(version)

        val defByName = definitions.associateBy { it.className }
        val rootId = 1
        var nextId = 1
        val libraryIds = mutableMapOf<Int, Int>()
        val classDefIds = mutableMapOf<String, Int>()
        val queue = ArrayDeque<Pair<Int, NrbfInstance>>()
        val pendingArrays = ArrayDeque<() -> Unit>()
        val stringRecords = mutableListOf<Pair<Int, String>>()

        fun allocateId(): Int {
            nextId += 1
            return nextId
        }

        fun libraryRecord(libraryId: Int): Int {
            if (libraryId !in libraryIds) {
                val id = allocateId()
                libraryIds[libraryId] = id
                output.byte(BINARY_LIBRARY)
                output.int32(id)
                output.lengthPrefixedString(libraryName(libraryId))
            }
            return libraryIds.getValue(libraryId)
        }

        // SerializedStreamHeader
        output.byte(HEADER)
        output.int32(rootId)
        output.int32(-1)
        output.int32(1)
        output.int32(0)

        // Libraries are referenced by class definitions, emit both up-front.
        libraryRecord(1)
        libraryRecord(2)

        fun writeByteArrayRecord(
            arrayId: Int,
            bytes: ByteArray,
        ) {
            output.byte(ARRAY_SINGLE_PRIMITIVE)
            output.int32(arrayId)
            output.int32(bytes.size)
            output.byte(2) // Byte
            bytes.forEach { output.byte(it.toInt()) }
        }

        fun writeObjectArrayRecord(
            arrayId: Int,
            type: NrbfType.TArray,
            items: List<Any?>,
        ) {
            val paddedLength = maxOf(4, if (items.isEmpty()) 0 else 1 shl ceilLog2(items.size))
            output.byte(BINARY_ARRAY)
            output.int32(arrayId)
            output.byte(0) // Single
            output.int32(1) // rank
            output.int32(paddedLength) // lengths
            output.byte(4) // Class
            output.lengthPrefixedString("${type.elementClassName}[]")
            output.int32(libraryRecord(type.libraryId))
            items.forEach { item ->
                val child = item as? NrbfInstance
                if (child == null) {
                    output.byte(OBJECT_NULL)
                } else {
                    val childId = allocateId()
                    output.byte(MEMBER_REFERENCE)
                    output.int32(childId)
                    queue.add(childId to child)
                }
            }
            val nullCount = paddedLength - items.size
            if (nullCount == 1) {
                output.byte(OBJECT_NULL)
            } else if (nullCount > 1 && nullCount <= 256) {
                output.byte(OBJECT_NULL_MULTIPLE_256)
                output.byte(nullCount)
            } else if (nullCount > 256) {
                output.byte(OBJECT_NULL_MULTIPLE)
                output.int32(nullCount)
            }
        }

        fun writeInstance(
            instance: NrbfInstance,
            objectId: Int,
        ) {
            val def = defByName[instance.className] ?: return
            val fields = def.fields.sortedBy { it.order }
            val firstDefinition = instance.className !in classDefIds
            val metadataId =
                if (firstDefinition) {
                    classDefIds[instance.className] = objectId
                    objectId
                } else {
                    classDefIds.getValue(instance.className)
                }
            if (firstDefinition) {
                output.byte(
                    if (instance.className.startsWith("System.")) {
                        SYSTEM_CLASS_WITH_MEMBERS_AND_TYPES
                    } else {
                        CLASS_WITH_MEMBERS_AND_TYPES
                    },
                )
            } else {
                output.byte(CLASS_WITH_ID)
                output.int32(objectId)
                output.int32(metadataId)
            }
            if (firstDefinition) {
                output.int32(objectId)
                output.lengthPrefixedString(instance.className)
                output.int32(fields.size)
                fields.forEach { output.lengthPrefixedString(it.name) }
                fields.forEach { output.byte(it.type.binaryType()) }
                fields.forEach { field ->
                    when (field.type) {
                        is NrbfType.TClass -> {
                            val type = field.type
                            val name =
                                if (type.genericParameter != null) {
                                    "${type.className}`1[[${type.genericParameter}, ${libraryName(1)}]]"
                                } else {
                                    type.className
                                }
                            output.lengthPrefixedString(name)
                            output.int32(libraryRecord(type.libraryId))
                        }
                        is NrbfType.TArray -> {
                            output.lengthPrefixedString("${field.type.elementClassName}[]")
                            output.int32(libraryRecord(field.type.libraryId))
                        }
                        is NrbfType.TString -> Unit
                        is NrbfType.TBytes -> output.byte(2)
                        else -> output.byte(field.type.primitiveType())
                    }
                }
                if (!instance.className.startsWith("System.")) {
                    output.int32(libraryRecord(def.libraryId))
                }
            }
            for (field in fields) {
                val value = instance.fields[field.name]
                when (field.type) {
                    is NrbfType.TString -> {
                        val text = value as? String ?: ""
                        val stringId = allocateId()
                        stringRecords.add(stringId to text)
                        output.byte(MEMBER_REFERENCE)
                        output.int32(stringId)
                    }
                    is NrbfType.TBytes -> {
                        val bytes = value as? ByteArray ?: byteArrayOf()
                        val arrayId = allocateId()
                        output.byte(MEMBER_REFERENCE)
                        output.int32(arrayId)
                        pendingArrays.add { writeByteArrayRecord(arrayId, bytes) }
                    }
                    is NrbfType.TClass -> {
                        val child = value as? NrbfInstance
                        if (child == null) {
                            output.byte(OBJECT_NULL)
                        } else {
                            val childId = allocateId()
                            output.byte(MEMBER_REFERENCE)
                            output.int32(childId)
                            queue.add(childId to child)
                        }
                    }
                    is NrbfType.TArray -> {
                        val items: List<Any?> = value as? List<*> ?: emptyList<Any?>()
                        val arrayId = allocateId()
                        output.byte(MEMBER_REFERENCE)
                        output.int32(arrayId)
                        pendingArrays.add { writeObjectArrayRecord(arrayId, field.type, items) }
                    }
                    is NrbfType.TBool -> output.byte(if (value as? Boolean == true) 1 else 0)
                    is NrbfType.TInt32 -> output.int32((value as? Number)?.toInt() ?: 0)
                    is NrbfType.TSingle ->
                        output.float32((value as? Number)?.toFloat() ?: 0f)
                    is NrbfType.TDouble ->
                        output.float64((value as? Number)?.toDouble() ?: 0.0)
                }
            }
        }

        writeInstance(root, rootId)
        while (queue.isNotEmpty() || pendingArrays.isNotEmpty()) {
            if (pendingArrays.isNotEmpty()) {
                pendingArrays.removeFirst().invoke()
            } else {
                val (id, instance) = queue.removeFirst()
                writeInstance(instance, id)
            }
        }
        for ((id, text) in stringRecords) {
            output.byte(BINARY_OBJECT_STRING)
            output.int32(id)
            output.lengthPrefixedString(text)
        }
        output.byte(MESSAGE_END)
        return output.toUint8Array().let { arr -> ByteArray(arr.length) { arr[it] } }
    }

    private fun ceilLog2(value: Int): Int {
        var exponent = 0
        var current = 1
        while (current < value) {
            current = current shl 1
            exponent++
        }
        return exponent
    }

    internal fun libraryName(libraryId: Int): String =
        if (libraryId == 2) {
            "SingingTool.Library, Version=1.0.0.0, Culture=neutral, PublicKeyToken=null"
        } else {
            "SingingTool.Model, Version=1.0.0.0, Culture=neutral, PublicKeyToken=null"
        }
}
