/*
 * InvalidCharacterTest.java
 * Copyright (C) 2026 Chris Burdess
 *
 * This file is part of Gonzalez, a streaming XML parser.
 * For more information please visit https://www.nongnu.org/gonzalez/
 *
 * Gonzalez is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Gonzalez is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 */

package org.bluezoo.gonzalez.transform;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests characters that XML does not allow: what the JSON functions make
 * of them, and the error if one reaches the serialiser.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class InvalidCharacterTest {

    /** Runs the body of the initial template over {@code <doc/>}. */
    private static String run(String body) throws Exception {
        return run("<doc/>", body);
    }

    private static String run(String source, String body) throws Exception {
        String stylesheet = "<xsl:stylesheet version='3.0' "
            + "xmlns:xsl='http://www.w3.org/1999/XSL/Transform' "
            + "xmlns:j='http://www.w3.org/2005/xpath-functions' "
            + "xmlns:map='http://www.w3.org/2005/xpath-functions/map' "
            + "exclude-result-prefixes='j map'>"
            + "<xsl:output omit-xml-declaration='yes'/>"
            + "<xsl:template match='/'><out>" + body + "</out></xsl:template></xsl:stylesheet>";
        TransformerFactory factory = new GonzalezTransformerFactory();
        Transformer transformer = factory.newTransformer(new StreamSource(
            new ByteArrayInputStream(stylesheet.getBytes(StandardCharsets.UTF_8))));
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        transformer.transform(new StreamSource(new ByteArrayInputStream(
            source.getBytes(StandardCharsets.UTF_8))), new StreamResult(result));
        return new String(result.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String value(String expression) throws Exception {
        return run("<xsl:value-of select=\"" + expression + "\"/>");
    }

    @Test
    public void jsonToXmlReplaces() throws Exception {
        assertEquals("<out>a\uFFFDb\uFFFDc\uFFFDd</out>", value(
            "json-to-xml('&quot;a\\u0000b\\fc\\uD800d&quot;')/j:string"));
        assertEquals("<out>k\uFFFD=v</out>", run("<xsl:for-each "
            + "select=\"json-to-xml('{&quot;k\\b&quot;: &quot;v&quot;}')/j:map/*\">"
            + "<xsl:value-of select=\"concat(@key, '=', .)\"/></xsl:for-each>"));
    }

    @Test
    public void jsonToXmlEscapes() throws Exception {
        assertEquals("<out>a\\u0000b\\fc\\\\d\\te\"/|true</out>", value(
            "json-to-xml('&quot;a\\u0000b\\fc\\\\d\\te\\&quot;\\/&quot;', map{'escape': true()})"
            + "/j:string/concat(., '|', @escaped)"));
        assertEquals("<out>k\\n|true|plain|</out>", run("<xsl:for-each "
            + "select=\"json-to-xml('{&quot;k\\n&quot;: &quot;plain&quot;}', map{'escape': true()})"
            + "/j:map/*\"><xsl:value-of select=\"concat(@key, '|', @escaped-key, '|', ., '|', "
            + "@escaped)\"/></xsl:for-each>"));
    }

    /** What is escaped in the XML is not escaped a second time in the JSON. */
    @Test
    public void xmlToJsonReadsEscapes() throws Exception {
        assertEquals("<out>{\"k\\n\":\"a\\\\b\"}</out>", value("xml-to-json(json-to-xml("
            + "'{&quot;k\\n&quot;: &quot;a\\\\b&quot;}', map{'escape': true()}))"));
    }

    @Test
    public void parseJsonReplaces() throws Exception {
        assertEquals("<out>a\uFFFDb</out>", value("parse-json('&quot;a\\u0000b&quot;')"));
        assertEquals("<out>\uFFFD=\uFFFD</out>", run("<xsl:variable name='m' "
            + "select=\"parse-json('{&quot;\\f&quot;: &quot;\\b&quot;}')\"/>"
            + "<xsl:value-of select=\"concat(map:keys($m), '=', $m?*)\"/>"));
    }

    @Test
    public void serialisationErrorHasItsCode() {
        try {
            run("<?xml version='1.1'?><doc>&#7;</doc>", "<xsl:copy-of select='.'/>");
            fail();
        } catch (Exception e) {
            StringBuilder messages = new StringBuilder();
            for (Throwable t = e; t != null; t = t.getCause()) {
                messages.append(t.getMessage()).append('\n');
            }
            assertTrue(messages.toString(), messages.toString().contains("SERE0006"));
        }
    }
}
