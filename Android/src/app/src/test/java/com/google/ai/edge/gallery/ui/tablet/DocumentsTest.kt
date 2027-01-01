package com.google.ai.edge.gallery.ui.tablet

import org.junit.Assert.*
import org.junit.Test
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class DocumentsTest {
    @Test fun essay() {
        val request = documentRequest("Open Word and write a 500 word essay on bees")!!
        assertEquals("bees.docx", request.filename)
        assertEquals(500, request.count)
        assertTrue(request.prompt!!.contains("bees"))
        assertEquals(250, documentRequest("Draft a 250-word report about oceans")!!.count)
        assertNull(documentRequest("How do I write an essay on bees"))
        assertNull(documentRequest("Open Word"))
        assertNull(documentRequest("Save this as project Rover"))
    }

    @Test fun files() {
        assertTrue(documentRequest("Save your last answer as a Word document called Bees")!!.previous)
        val note = documentRequest("Create a new file called Shopping saying Buy milk")!!
        assertEquals("Shopping.txt", note.filename)
        assertEquals("Buy milk", note.body)
        assertFalse(documentRequest("Make a text file called ../test")!!.filename.contains("/"))
        assertEquals("", documentRequest("Create a new file called Notes")!!.body)
    }

    @Test fun validPackage() {
        val parts = mutableSetOf<String>()
        ZipInputStream(docx("A & B\n<bee> 🐝").inputStream()).use { zip ->
            while (true) {
                val name = zip.nextEntry?.name ?: break
                parts.add(name)
                val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(zip.readBytes().inputStream())
                if (name == "word/document.xml") assertEquals("A & B<bee> 🐝", xml.documentElement.textContent)
            }
        }
        assertEquals(setOf("[Content_Types].xml","_rels/.rels","word/document.xml"), parts)
    }
}
