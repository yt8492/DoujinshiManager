package com.yt8492.doujinshimanager.shared.infra.repository

// LIKE ... ESCAPE '!' で、末尾に付ける % だけをワイルドカードにする。
internal fun likePrefixPattern(input: String): String = buildString {
    for (char in input) {
        if (char == '!' || char == '%' || char == '_') append('!')
        append(char)
    }
    append('%')
}
