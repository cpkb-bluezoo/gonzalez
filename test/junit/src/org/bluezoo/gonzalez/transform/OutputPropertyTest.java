/*
 * OutputPropertyTest.java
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
import javax.xml.transform.Templates;
import javax.xml.transform.Transformer;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Tests that output properties set on a Transformer take precedence over
 * those of the stylesheet's xsl:output.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class OutputPropertyTest {

    private static final String DOCUMENT = "<doc/>";

    private static Templates templates(String output) throws Exception {
        String stylesheet = "<xsl:stylesheet version='3.0' "
            + "xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>" + output
            + "<xsl:template match='/'><out><a>&#233;</a></out></xsl:template>"
            + "</xsl:stylesheet>";
        return new GonzalezTransformerFactory().newTemplates(
            new StreamSource(bytes(stylesheet)));
    }

    private static Transformer transformer(String output) throws Exception {
        return templates(output).newTransformer();
    }

    private static ByteArrayInputStream bytes(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] run(Transformer transformer) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        transformer.transform(new StreamSource(bytes(DOCUMENT)), new StreamResult(out));
        return out.toByteArray();
    }

    private static String text(Transformer transformer) throws Exception {
        return new String(run(transformer), StandardCharsets.UTF_8);
    }

    private static final String OMITTING =
        "<xsl:output omit-xml-declaration='yes'/>";

    @Test
    public void omitXmlDeclaration() throws Exception {
        Transformer transformer = transformer("");
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        assertEquals("<out><a>\u00e9</a></out>", text(transformer));
    }

    @Test
    public void keepXmlDeclaration() throws Exception {
        Transformer transformer = transformer(OMITTING);
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");
        String output = text(transformer);
        assertTrue(output, output.startsWith("<?xml "));
    }

    @Test
    public void identityTransform() throws Exception {
        Transformer transformer = new GonzalezTransformerFactory().newTransformer();
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        assertEquals("<doc/>", text(transformer));
    }

    @Test
    public void indent() throws Exception {
        Transformer transformer = transformer(OMITTING);
        transformer.setOutputProperty(OutputKeys.INDENT, "yes");
        String output = text(transformer);
        assertTrue(output, output.contains("<out>\n"));
    }

    @Test
    public void encoding() throws Exception {
        Transformer transformer = transformer("");
        transformer.setOutputProperty(OutputKeys.ENCODING, "ISO-8859-1");
        String output = new String(run(transformer), StandardCharsets.ISO_8859_1);
        assertTrue(output, output.contains("encoding=\"ISO-8859-1\""));
        assertTrue(output, output.contains("<a>\u00e9</a>"));
    }

    @Test
    public void standaloneAndVersion() throws Exception {
        Transformer transformer = transformer("");
        transformer.setOutputProperty(OutputKeys.STANDALONE, "yes");
        transformer.setOutputProperty(OutputKeys.VERSION, "1.1");
        String output = text(transformer);
        assertTrue(output, output.startsWith("<?xml version=\"1.1\""));
        assertTrue(output, output.contains("standalone=\"yes\""));
    }

    @Test
    public void propertiesReflectTheStylesheet() throws Exception {
        assertEquals("yes", transformer(OMITTING)
            .getOutputProperty(OutputKeys.OMIT_XML_DECLARATION));
    }

    /** What getOutputProperties returns can be given back. */
    @Test
    public void setWhatWasGot() throws Exception {
        Transformer transformer = transformer(OMITTING);
        transformer.setOutputProperties(transformer.getOutputProperties());
        assertEquals("yes", transformer.getOutputProperty(OutputKeys.OMIT_XML_DECLARATION));
        assertEquals("<out><a>\u00e9</a></out>", text(transformer));
    }

    @Test
    public void nullRestoresTheStylesheet() throws Exception {
        Transformer transformer = transformer("<xsl:output method='text'/>");
        transformer.setOutputProperty(OutputKeys.METHOD, "xml");
        transformer.setOutputProperties(null);
        assertEquals("text", transformer.getOutputProperty(OutputKeys.METHOD));
        assertEquals("\u00e9", text(transformer));
    }

    @Test
    public void settingsStayWithTheirTransformer() throws Exception {
        Templates templates = templates("");
        Transformer first = templates.newTransformer();
        first.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        text(first);
        String output = text(templates.newTransformer());
        assertTrue(output, output.startsWith("<?xml "));
    }
}
