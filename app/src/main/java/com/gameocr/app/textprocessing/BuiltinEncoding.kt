package com.gameocr.app.textprocessing

/** Stable IDs survive renaming, editing and reordering. Ordinary Lua actions are never inferred by name. */
internal enum class BuiltinEncoding(val id: String, val script: String) {
    BASE64("builtin.base64", """
        function process(text)
            local alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
            local function digit(n)
                local i = (n & 63) + 1
                return alphabet:sub(i, i)
            end
            local out = {}
            for i = 1, #text, 3 do
                local a, b, c = text:byte(i, i + 2)
                local n = (a << 16) | ((b or 0) << 8) | (c or 0)
                out[#out + 1] = digit(n >> 18) .. digit(n >> 12)
                    .. (b and digit(n >> 6) or "=") .. (c and digit(n) or "=")
            end
            return table.concat(out)
        end
    """.trimIndent()),
    UNICODE("builtin.unicode", """
        function process(text)
            local out = {}
            local function unit(n)
                out[#out + 1] = string.format("\\u%04X", n)
            end
            for _, cp in utf8.codes(text) do
                if cp < 0x10000 then
                    unit(cp)
                else
                    cp = cp - 0x10000
                    unit(0xD800 + (cp >> 10))
                    unit(0xDC00 + (cp & 1023))
                end
            end
            return table.concat(out)
        end
    """.trimIndent());

    fun action(name: String, enabled: Boolean) = TextProcessingAction.LuaScript(id, name, enabled, script)

    companion object {
        fun find(id: String) = entries.firstOrNull { it.id == id }

        fun toggle(actions: List<TextProcessingAction>, id: String, enabled: Boolean): List<TextProcessingAction> {
            val exclusive = enabled && find(id) != null
            return actions.map {
                when {
                    it.id == id -> it.withEnabled(enabled)
                    exclusive && find(it.id) != null -> it.withEnabled(false)
                    else -> it
                }
            }
        }
    }
}
