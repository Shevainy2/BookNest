package com.booknest.formats

import org.jsoup.nodes.Element

// Receiver-style conveniences. They live in a separate file from the two-argument helpers
// so there is no JVM signature clash, and they convert Jsoup's Elements to a List before
// filtering (Elements.filter(NodeFilter) would otherwise shadow Kotlin's filter lambda).

internal fun Element.childrenByLocal(name: String): List<Element> =
    childrenByLocal(this, name)

internal fun Element.elementsByLocal(name: String): List<Element> =
    elementsByLocal(this, name)

internal fun Element.attrByLocal(name: String): String =
    attrByLocal(this, name)
