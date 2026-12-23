package com.google.ai.edge.gallery.ui.llmchat

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class JarvisWebTest {
  @Test fun searchRequiresOptInOrExplicitCommand() {
    assertNull(JarvisWeb.query("Who invented radar?", false))
    assertEquals("radar", JarvisWeb.query("Search the web for radar", false))
    assertEquals("UK news", JarvisWeb.query("Search online for UK news", false))
    assertEquals("Who invented radar?", JarvisWeb.query("Who invented radar?", true))
    assertEquals("Tell me about Mars", JarvisWeb.query("Tell me about Mars", true))
  }

  @Test fun skipsPrivateLocalAndWeatherQueries() {
    for (text in listOf("What time is it?", "What's the weather in London?", "Hello",
        "Where is my tablet?", "What is the password?", "Search my contacts",
        "What is a@b.com?", "Who are you?", "What is " + "a".repeat(250))) {
      assertNull(text, JarvisWeb.query(text, true))
    }
  }

  @Test fun usesHttpsResultsAndEncodesSearchTerms() = runBlocking {
    val result = JarvisWeb.lookup("A & B") { url ->
      assertTrue(url.endsWith("q=A+%26+B"))
      """<rss><channel>
        <item><link>javascript:bad</link><description>bad</description></item>
        <item><title>Science</title><link>https://example.org/test</link>
        <description>A &amp; B</description></item>
      </channel></rss>"""
    }
    assertEquals(1, result.hits.size)
    assertTrue(result.context.contains("A & B"))
    assertTrue(result.footer.contains("https://example.org/test"))
  }

  @Test fun fallsBackToWikipediaAndStripsMarkup() = runBlocking {
    val result = JarvisWeb.lookup("Mars") {
      if ("bing.com" in it) error("offline")
      """{"pages":[{"title":"Mars","key":"Mars","excerpt":"The <span>red</span> planet"}]}"""
    }
    assertEquals("The red planet", result.hits.single().snippet)
    assertTrue(result.footer.contains("https://en.wikipedia.org/wiki/Mars"))
  }

  @Test fun unavailableAndUnsafeFeedsAreNotEvidence() = runBlocking {
    val result = JarvisWeb.lookup("Mars") { "<!DOCTYPE rss><rss/>" }
    assertTrue(result.hits.isEmpty())
    assertTrue(result.context.contains("could not verify"))
    assertTrue(result.footer.contains("unavailable"))
  }
}
