/*
 * JsonConversionTest.java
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
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * Tests the functions that convert to and from JSON with the jsonparser
 * library.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class JsonConversionTest {

    private static final String MAX_DEPTH =
        "http://www.nongnu.org/gonzalez/properties/max-json-depth";

    private static String stylesheet(String method, String body) {
        return "<xsl:stylesheet version='3.0' xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
            + "<xsl:output method='" + method + "' omit-xml-declaration='yes'/>"
            + "<xsl:template match='/'>" + body + "</xsl:template></xsl:stylesheet>";
    }

    /** Each element json-to-xml() makes, as name, key and own text. */
    private static final String DESCRIBE = stylesheet("text",
        "<xsl:value-of separator='|' select=\"for $e in"
        + " json-to-xml(string(/*), map{'duplicates':'use-first'})//*"
        + " return concat(local-name($e), ':', $e/@key, '=', string($e/text()))\"/>");

    /** The length of each string value and of each key. */
    private static final String LENGTHS = stylesheet("text",
        "<xsl:value-of separator='|' select=\"for $e in json-to-xml(string(/*))//*[@key]"
        + " return concat(string-length($e/@key), '=', string-length($e))\"/>");

    private static final String COUNT = stylesheet("text",
        "<xsl:value-of select='count(json-to-xml(string(/*))//*)'/>");

    private static StreamSource source(String xml) {
        return new StreamSource(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static String run(GonzalezTransformerFactory factory, String stylesheet,
            String text) throws Exception {
        Transformer transformer = factory.newTransformer(source(stylesheet));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        transformer.transform(source("<a>" + text + "</a>"), new StreamResult(out));
        return out.toString("UTF-8");
    }

    private static String run(String stylesheet, String text) throws Exception {
        return run(new GonzalezTransformerFactory(), stylesheet, text);
    }

    private static void rejects(GonzalezTransformerFactory factory, String stylesheet,
            String text, String expected) throws Exception {
        String result;
        try {
            result = run(factory, stylesheet, text);
        } catch (Exception e) {
            for (Throwable t = e; t != null; t = t.getCause()) {
                if (t.getMessage() != null && t.getMessage().contains(expected)) {
                    return;
                }
            }
            throw e;
        }
        fail("expected " + expected + ", got: " + result);
    }

    private static String repeat(String unit, int count) {
        StringBuilder sb = new StringBuilder(unit.length() * count);
        for (int i = 0; i < count; i++) {
            sb.append(unit);
        }
        return sb.toString();
    }

    private static String arrays(int depth) {
        return repeat("[", depth) + repeat("]", depth);
    }

    // ===== json-to-xml =====

    @Test
    public void testScalarValues() throws Exception {
        assertEquals("map:=|string:s=x\ty|string:e=|number:n=12.5|boolean:b=true|null:z=",
            run(DESCRIBE, "{\"s\":\"x\\ty\",\"e\":\"\",\"n\":12.5,\"b\":true,\"z\":null}"));
    }

    @Test
    public void testValueAtTheEndOfTheText() throws Exception {
        assertEquals("number:=42", run(DESCRIBE, "42"));
        assertEquals("boolean:=true", run(DESCRIBE, "true"));
        assertEquals("string:=end", run(DESCRIBE, "\"end\""));
    }

    @Test
    public void testLargeInteger() throws Exception {
        assertEquals("number:=12345678901234567890", run(DESCRIBE, "12345678901234567890"));
    }

    @Test
    public void testLongStringAndKey() throws Exception {
        assertEquals("1=100000", run(LENGTHS, "{\"k\":\"" + repeat("v", 100000) + "\"}"));
        assertEquals("5000=1", run(LENGTHS, "{\"" + repeat("k", 5000) + "\":\"v\"}"));
    }

    @Test
    public void testDuplicateKeysAreSkipped() throws Exception {
        assertEquals("map:=|string:a=1|string:b=3",
            run(DESCRIBE, "{\"a\":\"1\",\"a\":\"2\",\"b\":\"3\"}"));
        assertEquals("map:=|number:a=1|string:b=3",
            run(DESCRIBE, "{\"a\":1,\"a\":{\"x\":\"y\",\"z\":[\"w\"]},\"b\":\"3\"}"));
    }

    @Test
    public void testNestingDepthFollowsTheFactorySetting() throws Exception {
        assertEquals("256", run(COUNT, arrays(256)));
        rejects(new GonzalezTransformerFactory(), COUNT, arrays(257), "FOJS0001");

        GonzalezTransformerFactory factory = new GonzalezTransformerFactory();
        factory.setAttribute(MAX_DEPTH, Integer.valueOf(500));
        assertEquals("500", run(factory, COUNT, arrays(500)));
        rejects(factory, COUNT, arrays(501), "FOJS0001");

        factory = new GonzalezTransformerFactory();
        factory.setAttribute(MAX_DEPTH, Integer.valueOf(0));
        assertEquals("1500", run(factory, COUNT, arrays(1500)));
    }

    // ===== Serialisation =====

    /** JSON has no NaN or infinity: SERE0020. */
    @Test
    public void testSerializeRefusesValuesJsonCannotHold() throws Exception {
        String[] values = { "number('x')", "xs:double('INF')", "xs:double('-INF')" };
        for (String value : values) {
            String sheet = stylesheet("text",
                "<xsl:value-of select=\"serialize(" + value + ", map{'method':'json'})\""
                + " xmlns:xs='http://www.w3.org/2001/XMLSchema'/>");
            rejects(new GonzalezTransformerFactory(), sheet, "", "SERE0020");
        }
    }

    @Test
    public void testJsonOutputRefusesValuesJsonCannotHold() throws Exception {
        rejects(new GonzalezTransformerFactory(),
            stylesheet("json", "<xsl:sequence select=\"map{'n': number('x')}\"/>"),
            "", "SERE0020");
    }
}
