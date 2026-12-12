/*
 * AttributeDefaultLimitTest.java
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

package org.bluezoo.gonzalez;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import org.junit.Test;
import org.xml.sax.Attributes;
import org.xml.sax.EntityResolver;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests the limit on what attribute defaults can multiply a document into.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class AttributeDefaultLimitTest {

    private static final String THRESHOLD =
        "http://www.nongnu.org/gonzalez/properties/attribute-default-threshold";

    private static final class Counter extends DefaultHandler {
        long attributes;

        @Override
        public void startElement(String uri, String local, String name, Attributes atts) {
            attributes += atts.getLength();
        }
    }

    /** A DTD giving {@code e} one attribute whose name and value are {@code size} characters. */
    private static String dtd(int size) {
        return "<!DOCTYPE r [<!ATTLIST e a CDATA '" + repeat("v", size - 1) + "'>]>";
    }

    private static Counter parse(String document, Object threshold) throws Exception {
        Counter counter = new Counter();
        Parser parser = new Parser();
        parser.setContentHandler(counter);
        if (threshold != null) {
            parser.setProperty(THRESHOLD, threshold);
        }
        parser.parse(source(document));
        return counter;
    }

    private static void assertRejected(String document, Object threshold) throws Exception {
        try {
            parse(document, threshold);
            fail("expected the limit");
        } catch (SAXException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Attribute default limit"));
        }
    }

    /** Short elements given long values: far more than the document holds. */
    @Test
    public void multiplicationIsRejected() throws Exception {
        assertRejected(dtd(1000) + "<r>" + repeat("<e/>", 20000) + "</r>", null);
    }

    @Test
    public void manyDeclaredDefaultsAreRejected() throws Exception {
        StringBuilder sb = new StringBuilder("<!DOCTYPE r [<!ATTLIST e");
        for (int i = 0; i < 2000; i++) {
            sb.append(" a").append(i).append(" CDATA 'v'");
        }
        assertRejected(sb.append(">]><r>").append(repeat("<e/>", 4000)).append("</r>").toString(), null);
    }

    @Test
    public void aSmallDocumentMayBeMultiplied() throws Exception {
        assertEquals(5000, parse(dtd(1000) + "<r>" + repeat("<e/>", 5000) + "</r>", null).attributes);
    }

    /** A large document is allowed defaults in proportion to its size. */
    @Test
    public void aLargeDocumentMayHaveMoreThanTheThreshold() throws Exception {
        // 12,000,000 characters of defaults from 1.6 MB
        String element = "<e>" + repeat("t", 20) + "</e>";
        String document = dtd(200) + "<r>" + repeat(element, 60000) + "</r>";
        assertEquals(60000, parse(document, null).attributes);
        assertEquals(60000, pieces(document, 1000).attributes);
    }

    @Test
    public void thresholdCanBeSet() throws Exception {
        Parser parser = new Parser();
        assertEquals(Integer.valueOf(10000000), parser.getProperty(THRESHOLD));
        String document = dtd(1000) + "<r>" + repeat("<e/>", 100) + "</r>";
        assertRejected(document, Integer.valueOf(50000));
        assertEquals(100, parse(document, Integer.valueOf(100000)).attributes);
        String large = dtd(1000) + "<r>" + repeat("<e/>", 20000) + "</r>";
        assertEquals(20000, parse(large, Integer.valueOf(0)).attributes);
    }

    /** What an external entity holds is part of what has been read. */
    @Test
    public void externalEntitiesAddToTheSizeOfTheDocument() throws Exception {
        final String content = repeat("<e>" + repeat("t", 20) + "</e>", 60000);
        Counter counter = new Counter();
        Parser parser = new Parser();
        parser.setContentHandler(counter);
        parser.setFeature("http://xml.org/sax/features/external-general-entities", true);
        parser.setProperty("http://javax.xml.XMLConstants/property/accessExternalDTD", "all");
        parser.setEntityResolver(new EntityResolver() {
            @Override
            public InputSource resolveEntity(String publicId, String systemId) {
                return source(content);
            }
        });
        parser.parse(source("<!DOCTYPE r [<!ATTLIST e a CDATA '" + repeat("v", 199)
            + "'><!ENTITY big SYSTEM 'http://example.org/big'>]><r>&big;</r>"));
        assertEquals(60000, counter.attributes);
    }

    private static Counter pieces(String document, int chunk) throws Exception {
        Counter counter = new Counter();
        Parser parser = new Parser();
        parser.setContentHandler(counter);
        byte[] bytes = document.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = ByteBuffer.allocate(chunk + 65536);
        for (int offset = 0; offset < bytes.length; offset += chunk) {
            buffer.put(bytes, offset, Math.min(chunk, bytes.length - offset));
            buffer.flip();
            parser.receive(buffer);
            buffer.compact();
        }
        parser.close();
        return counter;
    }

    private static InputSource source(String text) {
        return new InputSource(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static String repeat(String unit, int count) {
        StringBuilder sb = new StringBuilder(unit.length() * count);
        for (int i = 0; i < count; i++) {
            sb.append(unit);
        }
        return sb.toString();
    }
}
