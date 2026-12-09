package io.nekohasekai.sagernet.utils

import io.nekohasekai.sagernet.database.ProxyEntity

/**
 * Region label for a profile row.
 *
 * Subscription names almost always carry the node location (a Chinese country name, a
 * country code such as `HK01`, or a flag emoji). Resolving that label is instant and needs
 * no extra request per node, which matters because the list can hold hundreds of profiles
 * and a latency test already starts one proxy instance per node.
 */
object NodeRegion {

    private val zhKeywords = linkedMapOf(
        "香港" to "香港",
        "澳门" to "澳门",
        "台湾" to "台湾",
        "日本" to "日本",
        "新加坡" to "新加坡",
        "美国" to "美国",
        "韩国" to "韩国",
        "英国" to "英国",
        "德国" to "德国",
        "法国" to "法国",
        "荷兰" to "荷兰",
        "加拿大" to "加拿大",
        "澳大利亚" to "澳大利亚",
        "澳洲" to "澳大利亚",
        "新西兰" to "新西兰",
        "印度尼西亚" to "印度尼西亚",
        "印尼" to "印度尼西亚",
        "印度" to "印度",
        "俄罗斯" to "俄罗斯",
        "土耳其" to "土耳其",
        "马来西亚" to "马来西亚",
        "泰国" to "泰国",
        "越南" to "越南",
        "菲律宾" to "菲律宾",
        "巴西" to "巴西",
        "阿根廷" to "阿根廷",
        "阿联酋" to "阿联酋",
        "瑞士" to "瑞士",
        "瑞典" to "瑞典",
        "波兰" to "波兰",
        "乌克兰" to "乌克兰",
        "芬兰" to "芬兰",
        "挪威" to "挪威",
        "丹麦" to "丹麦",
        "爱尔兰" to "爱尔兰",
        "意大利" to "意大利",
        "西班牙" to "西班牙",
        "墨西哥" to "墨西哥",
        "南非" to "南非",
        "埃及" to "埃及",
        "以色列" to "以色列",
        "沙特" to "沙特",
        "卡塔尔" to "卡塔尔",
        "科威特" to "科威特",
        "巴基斯坦" to "巴基斯坦",
        "孟加拉" to "孟加拉",
        "斯里兰卡" to "斯里兰卡",
        "尼泊尔" to "尼泊尔",
        "哈萨克" to "哈萨克",
        "蒙古" to "蒙古",
    )

    private val codeKeywords = linkedMapOf(
        "HK" to "HK",
        "MO" to "MO",
        "TW" to "TW",
        "JP" to "JP",
        "SG" to "SG",
        "US" to "US",
        "KR" to "KR",
        "UK" to "UK",
        "GB" to "UK",
        "DE" to "DE",
        "FR" to "FR",
        "NL" to "NL",
        "CA" to "CA",
        "AU" to "AU",
        "IN" to "IN",
        "RU" to "RU",
        "TR" to "TR",
        "MY" to "MY",
        "TH" to "TH",
        "VN" to "VN",
        "PH" to "PH",
        "ID" to "ID",
        "BR" to "BR",
        "AR" to "AR",
        "AE" to "AE",
        "CH" to "CH",
        "SE" to "SE",
        "PL" to "PL",
        "UA" to "UA",
        "FI" to "FI",
        "NO" to "NO",
        "DK" to "DK",
        "IE" to "IE",
        "IT" to "IT",
        "ES" to "ES",
        "MX" to "MX",
        "ZA" to "ZA",
        "EG" to "EG",
        "IL" to "IL",
        "SA" to "SA",
        "QA" to "QA",
        "KW" to "KW",
        "PK" to "PK",
        "BD" to "BD",
        "LK" to "LK",
        "NP" to "NP",
        "KZ" to "KZ",
        "MN" to "MN",
        "NZ" to "NZ",
    )

    fun of(profile: ProxyEntity): String? = of(profile.displayName())

    fun of(name: String): String? {
        flag(name)?.let { return it }
        for ((keyword, label) in zhKeywords) {
            if (name.contains(keyword, ignoreCase = true)) return label
        }
        val upper = name.uppercase()
        for ((code, label) in codeKeywords) {
            // Digits and punctuation act as boundaries too (`HK03`), while letters do not
            // (`RUS` must not match `US`, `INDIA` must not match `IN`).
            val pattern = Regex("(?<![A-Z])${Regex.escape(code)}(?![A-Z])")
            if (pattern.containsMatchIn(upper)) return label
        }
        return null
    }

    /** Regional-indicator pair (🇭🇰). Returned as-is; the font renders it as a flag. */
    private fun flag(name: String): String? {
        val points = name.codePoints().toArray()
        for (i in 0 until points.size - 1) {
            if (points[i] in REGIONAL_FIRST..REGIONAL_LAST &&
                points[i + 1] in REGIONAL_FIRST..REGIONAL_LAST
            ) {
                return String(Character.toChars(points[i])) +
                        String(Character.toChars(points[i + 1]))
            }
        }
        return null
    }

    private const val REGIONAL_FIRST = 0x1F1E6
    private const val REGIONAL_LAST = 0x1F1FF
}