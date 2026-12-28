package com.google.ai.edge.gallery.ui.workshop

import com.google.ai.edge.gallery.ui.llmchat.JarvisWeb
import com.google.ai.edge.gallery.ui.llmchat.WebHit
import java.net.URI
import java.net.URLEncoder
import kotlin.math.ceil

internal enum class Market(val domain: String, val unit: String, val symbol: String) {
    UK("amazon.co.uk","GBP","£"), AU("amazon.com.au","AUD","$"), US("amazon.com","USD","$")
}

internal data class Supply(val material: String, val grams: Float, val market: Market) {
    val query get() = when(material) {
        "PLA", "ABS" -> "$material filament 1kg"
        "Oak" -> "solid oak wood block"
        "Acrylic" -> "solid acrylic block"
        "Foam" -> "EVA foam sheets"
        else -> "$material solid bar stock"
    }
    val encoded get() = URLEncoder.encode(query, "UTF-8")
    val amazon get() = "https://www.${market.domain}/s?k=$encoded"
    val localSupplier get() = "https://www.bunnings.com.au/search/products?q=$encoded"
    val compare get() = "https://www.google.com/search?tbm=shop&gl=${if (market==Market.UK) "GB" else market.name}&q=$encoded"
    fun price(hit: WebHit): String? {
        val host = runCatching { URI(hit.url).host }.getOrNull() ?: return null
        if (host !in setOf(market.domain,"www.${market.domain}") || !hit.url.contains("/dp/")) return null
        if (!Regex("""(?i)\b$material\b""").containsMatchIn(hit.title)) return null
        if (material == "Foam" && !Regex("""(?i)\bEVA\b""").containsMatchIn(hit.title)) return null
        if (material in listOf("PLA","ABS") && !Regex("""(?i)\b1\s*kg\b""").containsMatchIn(hit.title)) return null
        if (market == Market.AU && Regex("""(?i)(?:US|NZ|CA|HK|SG)\s*[$]|\bUSD\b""").containsMatchIn(hit.title+" "+hit.snippet)) return null
        val prices = Regex(Regex.escape(market.symbol) + """\s*[0-9]{1,4}\.[0-9]{2}\b""")
            .findAll(hit.title + " " + hit.snippet).map { it.value }.distinct().toList()
        return prices.singleOrNull()
    }
    fun quantity() = if (material in listOf("PLA","ABS")) " • at least ${ceil(grams/1000).toInt()} × 1 kg" else ""
}

internal fun Project.supplies(market: Market) = parts.groupBy { it.material }.map { (material, parts) ->
    Supply(material, parts.sumOf { (it.grams-it.ballast).toDouble() }.toFloat(), market)
}

internal suspend fun Supply.findListing(): WebHit? =
    JarvisWeb.shopResults("site:${market.domain} $query").firstOrNull { price(it) != null }
