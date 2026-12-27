package nl.adaptivity.xmlutil.core

import nl.adaptivity.xmlutil.XmlReader
import nl.adaptivity.xmlutil.newGenericReader
import nl.adaptivity.xmlutil.xmlStreaming
import java.io.InputStream

@Suppress("FunctionName")
fun AndroidXmlReader(input: InputStream, encoding: String): XmlReader =
    xmlStreaming.newGenericReader(input.reader(charset(encoding)))
