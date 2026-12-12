/*
 * JsonDepthTest.java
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
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests that {@code parse-json()} limits how deeply the JSON it is given may
 * nest, rather than recursing until the stack is exhausted, and that the
 * factory can change the limit.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class JsonDepthTest {

    private static final String STYLESHEET =
        "<xsl:stylesheet version='3.0' xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
        + "<xsl:output omit-xml-declaration='yes'/>"
        + "<xsl:template match='/'>"
        + "<out><xsl:value-of select='count(parse-json(string(/*)))'/></out>"
        + "</xsl:template></xsl:stylesheet>";

    private static String arrays(int depth) {
        StringBuilder sb = new StringBuilder(depth * 2);
        for (int i = 0; i < depth; i++) {
            sb.append('[');
        }
        for (int i = 0; i < depth; i++) {
            sb.append(']');
        }
        return sb.toString();
    }

    private static String objects(int depth) {
        StringBuilder sb = new StringBuilder(depth * 6);
        for (int i = 1; i < depth; i++) {
            sb.append("{\"a\":");
        }
        sb.append("{}");
        for (int i = 1; i < depth; i++) {
            sb.append('}');
        }
        return sb.toString();
    }

    private static StreamSource source(String xml) {
        return new StreamSource(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static final String MAX_DEPTH =
        "http://www.nongnu.org/gonzalez/properties/max-json-depth";

    private static final String STYLESHEET_ACCESS =
        "http://javax.xml.XMLConstants/property/accessExternalStylesheet";

    private static GonzalezTransformerFactory limitedTo(Object depth) {
        GonzalezTransformerFactory factory = new GonzalezTransformerFactory();
        factory.setAttribute(MAX_DEPTH, depth);
        return factory;
    }

    private static String parse(String json) throws Exception {
        return parse(new GonzalezTransformerFactory(), json);
    }

    private static String parse(GonzalezTransformerFactory factory, String json)
            throws Exception {
        return run(factory, STYLESHEET, "<a>" + json + "</a>");
    }

    private static String run(GonzalezTransformerFactory factory, String stylesheet,
            String input) throws Exception {
        Transformer transformer = factory.newTransformer(source(stylesheet));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        transformer.transform(source(input),
            new StreamResult(out));
        return out.toString("UTF-8");
    }

    private static void reject(String json) throws Exception {
        reject(new GonzalezTransformerFactory(), STYLESHEET, "<a>" + json + "</a>");
    }

    private static void reject(GonzalezTransformerFactory factory, String stylesheet,
            String input) throws Exception {
        try {
            run(factory, stylesheet, input);
        } catch (Exception e) {
            for (Throwable t = e; t != null; t = t.getCause()) {
                if (t.getMessage() != null && t.getMessage().contains("nesting limit")) {
                    return;
                }
            }
            throw e;
        }
        fail("expected the nesting limit to be exceeded");
    }

    @Test
    public void testNestingUpToTheLimit() throws Exception {
        assertEquals("<out>1</out>", parse(arrays(256)));
        assertEquals("<out>1</out>", parse(objects(256)));
    }

    @Test
    public void testNestingBeyondTheLimit() throws Exception {
        reject(arrays(257));
        reject(objects(257));
    }

    @Test
    public void testLimitCanBeChanged() throws Exception {
        assertEquals(Integer.valueOf(256), new GonzalezTransformerFactory().getAttribute(MAX_DEPTH));
        assertEquals("<out>1</out>", parse(limitedTo(Integer.valueOf(3)), arrays(3)));
        reject(limitedTo(Integer.valueOf(3)), STYLESHEET, "<a>" + arrays(4) + "</a>");
        reject(limitedTo("3"), STYLESHEET, "<a>" + objects(4) + "</a>");
        assertEquals("<out>1</out>", parse(limitedTo(Integer.valueOf(500)), objects(500)));
        assertEquals("<out>1</out>", parse(limitedTo(Integer.valueOf(0)), arrays(1000)));
        assertEquals(Integer.valueOf(3), limitedTo("3").getAttribute(MAX_DEPTH));
    }

    @Test(expected = IllegalArgumentException.class)
    public void testLimitMustBeANumber() {
        limitedTo("deep");
    }

    @Test
    public void testLimitAppliesToStaticExpressions() throws Exception {
        String stylesheet =
            "<xsl:stylesheet version='3.0' xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
            + "<xsl:output omit-xml-declaration='yes'/>"
            + "<xsl:variable name='n' static='yes' select=\"count(parse-json('[[[[]]]]'))\"/>"
            + "<xsl:template match='/'><out><xsl:value-of select='$n'/></out></xsl:template>"
            + "</xsl:stylesheet>";
        assertEquals("<out>1</out>", run(limitedTo(Integer.valueOf(4)), stylesheet, "<a/>"));
        reject(limitedTo(Integer.valueOf(3)), stylesheet, "<a/>");
    }

    /** A stylesheet run by fn:transform() is held to its caller's limit. */
    @Test
    public void testLimitAppliesToTransformFunction() throws Exception {
        File inner = File.createTempFile("json-depth", ".xsl");
        inner.deleteOnExit();
        Files.write(inner.toPath(), (
            "<xsl:stylesheet version='3.0' xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
            + "<xsl:template name='go'>"
            + "<out><xsl:value-of select=\"count(parse-json('[[[[]]]]'))\"/></out>"
            + "</xsl:template></xsl:stylesheet>").getBytes(StandardCharsets.UTF_8));
        String stylesheet =
            "<xsl:stylesheet version='3.0' xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
            + "<xsl:output omit-xml-declaration='yes'/>"
            + "<xsl:template match='/'>"
            + "<xsl:sequence select=\"transform(map{'stylesheet-location': string(a),"
            + " 'initial-template': QName('', 'go')})?output\"/>"
            + "</xsl:template></xsl:stylesheet>";
        String input = "<a>" + inner.toURI() + "</a>";

        GonzalezTransformerFactory factory = limitedTo(Integer.valueOf(4));
        factory.setAttribute(STYLESHEET_ACCESS, "file");
        assertEquals("<out>1</out>", run(factory, stylesheet, input));
        factory = limitedTo(Integer.valueOf(3));
        factory.setAttribute(STYLESHEET_ACCESS, "file");
        // fn:transform() does not pass on why its stylesheet failed; the
        // limit is all that differs from the run above
        try {
            run(factory, stylesheet, input);
        } catch (TransformerException e) {
            return;
        }
        fail("expected the nesting limit to be exceeded");
    }

    @Test
    public void testDeepNestingDoesNotExhaustTheStack() throws Throwable {
        final Throwable[] thrown = new Throwable[1];
        Thread thread = new Thread(null, new Runnable() {
            @Override
            public void run() {
                try {
                    reject(arrays(100000));
                    reject(objects(100000));
                } catch (Throwable t) {
                    thrown[0] = t;
                }
            }
        }, "small-stack", 512 * 1024);
        thread.start();
        thread.join();
        if (thrown[0] != null) {
            throw thrown[0];
        }
    }
}
