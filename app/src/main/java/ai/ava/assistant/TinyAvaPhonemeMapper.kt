package ai.ava.assistant

/** tiny-ava v2's pinned Persian IPA vocabulary and ByT5 byte tokenizer. */
object TinyAvaPhonemeMapper {
    private const val BOS = "<bos>"
    private const val EOS = "<eos>"
    private const val SP = "<sp>"
    private const val UNK = "<unk>"
    private val symbols = listOf(
        "<pad>", BOS, EOS, SP, UNK, ",", ".", "?", "!", ";", ":", "\"", "'", "(", ")", "—", "…",
        "p","b","t","d","k","ɡ","f","v","θ","ð","s","z","ʃ","ʒ","h","m","n","ŋ","l","ɹ","j","w","tʃ","dʒ","ɾ","ʔ","q","x","r",
        "ə","ɐ","ɚ","ᵻ","ɪ","i","iː","ɛ","æ","ʌ","ɑː","ɔ","ɔː","ʊ","uː","ɜː","eɪ","aɪ","ɔɪ","oʊ","aʊ","iə","oː","ɑːɹ","ɔːɹ","oːɹ","ɪɹ","ɛɹ","ʊɹ","aɪɚ","aɪə","əl","n̩","a","e","o","u","ɑ"
    )
    private val ids = symbols.withIndex().associate { it.value to it.index }
    private val phones = symbols.drop(17).toSet()
    private val vowels = symbols.drop(46).toSet()
    private val reprMap = mapOf(
        'a' to "a", 'A' to "ɑ", 'e' to "e", 'o' to "o", 'i' to "i", 'u' to "u",
        'p' to "p", 'b' to "b", 't' to "t", 'd' to "d", 'k' to "k", 'g' to "ɡ", 'q' to "q", '?' to "ʔ",
        'f' to "f", 'v' to "v", 's' to "s", 'z' to "z", 'S' to "ʃ", 'Z' to "ʒ", ';' to "ʒ", 'x' to "x", 'h' to "h",
        'C' to "tʃ", 'j' to "dʒ", 'm' to "m", 'n' to "n", 'l' to "l", 'r' to "r", 'y' to "j"
    )

    fun encodeBytes(text: String): LongArray {
        val bytes = text.toByteArray(Charsets.UTF_8)
        return LongArray(bytes.size + 1) { i -> if (i == bytes.size) 1L else (bytes[i].toInt() and 0xff) + 3L }
    }

    fun decodeBytes(ids: List<Int>): String {
        val bytes = ByteArray(ids.size)
        var size = 0
        ids.forEach { if (it in 3..258) bytes[size++] = (it - 3).toByte() }
        return String(bytes, 0, size, Charsets.UTF_8).trim()
    }

    fun chunks(text: String): List<Pair<Boolean, String>> {
        val folded = text.replace('،', ',').replace('؟', '?').replace('؛', ';').replace('«', '"').replace('»', '"')
        val punctuation = setOf(',', '.', '?', '!', ';', ':', '"', '\'', '(', ')', '—', '…')
        val out = mutableListOf<Pair<Boolean, String>>()
        var start = 0
        folded.forEachIndexed { index, ch ->
            if (ch in punctuation) {
                folded.substring(start, index).trim().takeIf { it.isNotEmpty() }?.let { out += false to it }
                out += true to ch.toString()
                start = index + 1
            }
        }
        folded.substring(start).trim().takeIf { it.isNotEmpty() }?.let { out += false to it }
        return out
    }

    fun words(repr: String): List<List<Pair<String, Int>>> {
        val result = mutableListOf<List<Pair<String, Int>>>()
        for (raw in repr.trim().split(Regex("\\s+"))) {
            if (raw.isEmpty()) continue
            val (rawStem, ezafe) = when {
                raw.endsWith("-ye") && raw.length > 3 -> raw.dropLast(3) to "ye"
                raw.endsWith("-e") && raw.length > 2 -> raw.dropLast(2) to "e"
                else -> raw to ""
            }
            var stem = rawStem.replace("-", "")
            if (stem.length >= 2 && stem[0] == '?' && stem[1] in "aAeoiu") stem = stem.substring(1)
            val word = mutableListOf<Pair<String, Int>>()
            var i = 0
            while (i < stem.length) {
                if (i + 1 < stem.length && stem[i] == 'z' && stem[i + 1] == 'h') {
                    word += "ʒ" to 0; i += 2; continue
                }
                reprMap[stem[i]]?.let { word += it to 0 }
                i++
            }
            for (k in word.lastIndex downTo 0) {
                if (word[k].first in vowels) { word[k] = word[k].first to 1; break }
            }
            ezafe.forEach { ch -> reprMap[ch]?.let { word += it to if (it in vowels) 2 else 0 } }
            if (word.isNotEmpty()) result += word
        }
        return result
    }

    fun tokenize(chunks: List<Pair<Boolean, Any>>): Pair<LongArray, LongArray>? {
        val seq = mutableListOf(BOS)
        val stress = mutableListOf(0L)
        for ((isPunctuation, value) in chunks) {
            if (isPunctuation) {
                val mark = value as String
                if (seq.last() != mark && mark in ids) { seq += mark; stress += 0L }
            } else {
                @Suppress("UNCHECKED_CAST")
                val wordList = value as List<List<Pair<String, Int>>>
                for (word in wordList) {
                    if (seq.last() in phones || seq.last() == UNK) { seq += SP; stress += 0L }
                    for ((phone, level) in word) {
                        if (phone in phones) { seq += phone; stress += level.toLong() }
                        else { seq += UNK; stress += 0L }
                    }
                }
            }
        }
        seq += EOS; stress += 0L
        if (seq.none { it in phones }) return null
        return LongArray(seq.size) { ids.getValue(seq[it]).toLong() } to stress.toLongArray()
    }
}