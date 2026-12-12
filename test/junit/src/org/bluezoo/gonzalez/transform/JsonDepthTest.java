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
import java.nio.charset.StandardCharsets;

import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests that {@code parse-json()} limits how deeply the JSON it is given may
 * nest, rather than recursing until the stack is exhausted.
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

    private static String parse(String json) throws Exception {
        Transformer transformer = new GonzalezTransformerFactory()
            .newTransformer(source(STYLESHEET));
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        transformer.transform(source("<a>" + json + "</a>"),
            new StreamResult(out));
        return out.toString("UTF-8");
    }

    private static void reject(String json) throws Exception {
        try {
            parse(json);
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
