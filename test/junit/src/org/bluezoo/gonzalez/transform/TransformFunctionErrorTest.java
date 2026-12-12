/*
 * TransformFunctionErrorTest.java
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
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import javax.xml.XMLConstants;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertTrue;

/**
 * Tests that an error raised by fn:transform says what went wrong in the
 * stylesheet that it ran.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class TransformFunctionErrorTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /** Runs a stylesheet with fn:transform and returns the caught error. */
    private String caught(String inner) throws Exception {
        File file = new File(folder.getRoot(), "inner.xsl");
        OutputStream out = new FileOutputStream(file);
        try {
            out.write(("<xsl:stylesheet version='3.0' "
                + "xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>" + inner
                + "</xsl:stylesheet>").getBytes(StandardCharsets.UTF_8));
        } finally {
            out.close();
        }
        String stylesheet = "<xsl:stylesheet version='3.0' "
            + "xmlns:xsl='http://www.w3.org/1999/XSL/Transform' "
            + "xmlns:err='http://www.w3.org/2005/xqt-errors' exclude-result-prefixes='err'>"
            + "<xsl:output omit-xml-declaration='yes'/>"
            + "<xsl:template match='doc'><xsl:try>"
            + "<xsl:sequence select=\"transform(map{'stylesheet-location': 'inner.xsl', "
            + "'source-node': ., 'delivery-format': 'serialized'})?output\"/>"
            + "<xsl:catch><xsl:value-of select=\"concat(local-name-from-QName($err:code), "
            + "' | ', $err:description)\"/></xsl:catch>"
            + "</xsl:try></xsl:template></xsl:stylesheet>";
        TransformerFactory factory = new GonzalezTransformerFactory();
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "file");
        String systemId = new File(folder.getRoot(), "main.xsl").toURI().toString();
        Transformer transformer = factory.newTransformer(new StreamSource(
            new ByteArrayInputStream(stylesheet.getBytes(StandardCharsets.UTF_8)), systemId));
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        transformer.transform(new StreamSource(new ByteArrayInputStream(
            "<doc/>".getBytes(StandardCharsets.UTF_8))), new StreamResult(result));
        return new String(result.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void assertExplains(String caught, String reason) {
        assertTrue(caught, caught.startsWith("FOXT0003 | "));
        assertTrue(caught, caught.contains(reason));
    }

    @Test
    public void errorWhileRunning() throws Exception {
        String inner = "<xsl:template match='*'>"
            + "<xsl:value-of select=\"error((), 'the reason')\"/></xsl:template>";
        assertExplains(caught(inner), "the reason");
    }

    @Test
    public void errorWhileCompiling() throws Exception {
        String inner = "<xsl:template match='*'><xsl:nosuch/></xsl:template>";
        assertExplains(caught(inner), "nosuch");
    }
}
