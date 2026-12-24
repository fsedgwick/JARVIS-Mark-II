package com.google.ai.edge.gallery.ui.llmchat

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class JarvisWebTest {
  @Test fun searchIsAutomaticAndAlsoAcceptsExplicitCommands() {
    assertEquals("radar", JarvisWeb.query("Search the web for radar"))
    assertEquals("UK news", JarvisWeb.query("Search online for UK news"))
    assertEquals("Who invented radar?", JarvisWeb.query("Who invented radar?"))
    assertEquals("Tell me about Mars", JarvisWeb.query("Tell me about Mars"))
  }

  @Test fun skipsPrivateLocalAndWeatherQueries() {
    for (text in listOf("What time is it?", "What's the weather in London?", "Hello",
        "Where is my tablet?", "What is the password?", "Search my contacts",
        "What is a@b.com?", "Who are you?", "What is " + "a".repeat(250))) {
      assertNull(text, JarvisWeb.query(text))
    }
  }

  @Test fun usesHttpsResultsAndEncodesSearchTerms() = runBlocking {
    val result = JarvisWeb.lookup("A & B") { url ->
      if ("wikipedia.org" in url) error("offline")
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

  @Test fun conversationalRequestsReachSearchWithoutSendingPrivateQuestions() {
    assertEquals("who invented radar?", JarvisWeb.query("Can you tell me who invented radar?"))
    assertEquals("Mars", JarvisWeb.query("Jarvis, could you look up Mars"))
    assertEquals("NASA", JarvisWeb.query("Please search for NASA"))
    assertNull(JarvisWeb.query("Can you tell me what my password is?"))
    assertNull(JarvisWeb.query("Look up my contacts"))
    assertNull(JarvisWeb.query("Can you access the internet?"))
  }

  @Test fun wikipediaGetsATopicAndEmptySearchDiffersFromOutage() = runBlocking {
    val empty = JarvisWeb.lookup("What is the solar system?") { url ->
      if ("bing.com" in url) error("unavailable")
      assertTrue(url.endsWith("=solar+system"))
      """{"pages":[]}"""
    }
    assertTrue(empty.footer.contains("no matching"))
    val outage = JarvisWeb.lookup("Mars") { error("offline") }
    assertTrue(outage.unavailable)
  }

  @Test fun worldCupWinnerQuestionReachesTheFinalWhenBingFails() = runBlocking {
    val question = "What the winner of the FIFA World Cup was in 2026?"
    val query = requireNotNull(JarvisWeb.query(question))
    val evidence = JarvisWeb.lookup(query) { url ->
      if ("bing.com" in url) error("unavailable")
      assertTrue(url.endsWith("=2026+FIFA+World+Cup+final"))
      """{"pages":[{"title":"2026 FIFA World Cup final","key":"Final","excerpt":"Sample match report"}]}"""
    }
    assertTrue(evidence.context.contains("Sample match report"))
  }

  @Test fun historicalWinnersAreYearSpecificAndIgnoreOtherCompetitions() {
    assertTrue(JarvisWeb.historicalAnswer("Who won the World Cup in 1998 for FIFA mens?")!!.startsWith("France "))
    assertTrue(JarvisWeb.historicalAnswer("Who won the 2002 World Cup?")!!.startsWith("Brazil "))
    assertTrue(JarvisWeb.historicalAnswer("Who won the 2022 FIFA World Cup?")!!.startsWith("Argentina "))
    for (other in listOf("1998 rugby", "1998 women's", "1998 and 2002", "2026", "1998 club")) {
      assertNull(JarvisWeb.historicalAnswer("Who won the $other World Cup?"))
    }
  }

  @Test fun unrelatedAndWrongYearResultsTriggerFallback() = runBlocking {
    val result = JarvisWeb.lookup("Who won the 2026 FIFA World Cup?") {
      if ("bing.com" in it) """<rss><channel>
        <item><link>https://example.org/golf</link><description>Royal Melbourne Golf Club 2026</description></item>
        <item><link>https://example.org/old</link><description>2002 FIFA World Cup final</description></item>
      </channel></rss>"""
      else """{"pages":[{"title":"2026 FIFA World Cup final","key":"Final","excerpt":"Match report"}]}"""
    }
    assertTrue(result.hits.single().url.contains("wikipedia.org"))
  }

  @Test fun comparesWebResultsWithArticleText() = runBlocking {
    val evidence = JarvisWeb.lookup("Explain Mars") {
      if ("bing.com" in it) """<rss><channel><item><title>Mars</title><description>Planet Mars</description><link>https://example.org/mars</link></item></channel></rss>"""
      else """{"query":{"pages":[{"title":"Mars","extract":"Mars has two moons."}]}}"""
    }
    assertEquals(2, evidence.hits.size)
    assertTrue(evidence.context.contains("two moons"))
    assertTrue(evidence.context.contains("example.org"))
  }

  @Test fun followUpYearAppliesOnlyToPreviousTournamentQuestions() {
    val previous = "Who won the 1998 FIFA World Cup?"
    for (text in listOf("What about 2002?", "I meant 2002", "And 2002")) {
      val query = requireNotNull(JarvisWeb.query(text, previous))
      assertTrue(JarvisWeb.historicalAnswer(query)!!.startsWith("Brazil "))
    }
    assertNull(JarvisWeb.query("And 2002", "My password is private"))
  }

  @Test fun spokenWorldCupQuestionsKeepTheRequestedYear() {
    for (question in listOf(
      "Who won 1998 world cup fifa mens",
      "Who won nineteen ninety-eight World Cup FIFA men's?",
      "Who one 19 98 worldcup FIFA mens please",
    )) {
      val query = requireNotNull(JarvisWeb.query(question))
      assertEquals("France won the 1998 men's FIFA World Cup.", JarvisWeb.historicalAnswer(query))
    }
    val correction = JarvisWeb.query("I meant nineteen ninety eight", "Who won the 1982 World Cup?")
    assertTrue(JarvisWeb.historicalAnswer(requireNotNull(correction))!!.startsWith("France "))
  }
}
