/*
 * CircularDefinitionTest.java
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

import javax.xml.transform.ErrorListener;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests that definitions that depend on themselves are reported as such,
 * rather than followed until the stack is exhausted.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class CircularDefinitionTest {

    private static final String DOCUMENT = "<doc id='1'/>";

    private static Transformer compile(String body) throws TransformerException {
        String stylesheet = "<xsl:stylesheet version='3.0' "
            + "xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
            + "<xsl:output omit-xml-declaration='yes'/>" + body + "</xsl:stylesheet>";
        TransformerFactory factory = new GonzalezTransformerFactory();
        factory.setErrorListener(new ErrorListener() {
            @Override
            public void warning(TransformerException e) {
            }

            @Override
            public void error(TransformerException e) throws TransformerException {
                throw e;
            }

            @Override
            public void fatalError(TransformerException e) throws TransformerException {
                throw e;
            }
        });
        return factory.newTransformer(new StreamSource(bytes(stylesheet)));
    }

    private static String transform(String body) throws TransformerException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        compile(body).transform(new StreamSource(bytes(DOCUMENT)), new StreamResult(out));
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static ByteArrayInputStream bytes(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String messages(Throwable e) {
        StringBuilder all = new StringBuilder();
        for (Throwable t = e; t != null && t.getCause() != t; t = t.getCause()) {
            all.append(t.getMessage()).append(" | ");
        }
        return all.toString();
    }

    private static void assertReports(String code, TransformerException e) {
        String all = messages(e);
        assertTrue(all, all.contains(code));
    }

    // ===== Attribute sets, a static error =====

    private static void assertStaticCycle(String attributeSets) {
        try {
            compile(attributeSets + "<xsl:template match='doc'><out/></xsl:template>");
            fail("Cycle not reported");
        } catch (TransformerException e) {
            assertTrue(e.toString(), e instanceof TransformerConfigurationException);
            assertReports("XTSE0720", e);
        }
    }

    @Test
    public void attributeSetUsingItself() {
        assertStaticCycle("<xsl:attribute-set name='a' use-attribute-sets='a'/>");
    }

    @Test
    public void attributeSetsUsingEachOther() {
        assertStaticCycle("<xsl:attribute-set name='a' use-attribute-sets='b'/>"
            + "<xsl:attribute-set name='b' use-attribute-sets='c'/>"
            + "<xsl:attribute-set name='c' use-attribute-sets='a'/>");
    }

    /** The cycle only shows once the declarations of one set are combined. */
    @Test
    public void attributeSetCycleAcrossDeclarations() {
        assertStaticCycle("<xsl:attribute-set name='a'/>"
            + "<xsl:attribute-set name='a' use-attribute-sets='b'/>"
            + "<xsl:attribute-set name='b' use-attribute-sets='a'/>");
    }

    /** Sets shared many times over are not a cycle, and are checked once each. */
    @Test(timeout = 20000)
    public void sharedAttributeSetsAreNotACycle() throws Exception {
        StringBuilder sets = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            sets.append("<xsl:attribute-set name='s").append(i)
                .append("' use-attribute-sets='s").append(i + 1)
                .append(" s").append(i + 2).append("'/>");
        }
        sets.append("<xsl:attribute-set name='s60'/><xsl:attribute-set name='s61'/>");
        assertEquals("<out/>", transform(sets
            + "<xsl:template match='doc'><out/></xsl:template>"));
    }

    // ===== Keys reached through a key() pattern, a dynamic error =====

    private static void assertDynamicCycle(String body) throws TransformerException {
        Transformer transformer = compile(body);
        try {
            transformer.transform(new StreamSource(bytes(DOCUMENT)),
                new StreamResult(new ByteArrayOutputStream()));
            fail("Cycle not reported");
        } catch (TransformerException e) {
            assertReports("XTDE0640", e);
        }
    }

    /** As the W3C test error-0640a. */
    @Test
    public void keyMatchingItself() throws Exception {
        assertDynamicCycle("<xsl:key name='k' use='name()' match=\"key('k', '1')\"/>"
            + "<xsl:template match='doc'><xsl:value-of select=\"key('k', 'x')\"/>"
            + "</xsl:template>");
    }

    @Test
    public void keysMatchingEachOther() throws Exception {
        assertDynamicCycle("<xsl:key name='k' use='name()' match=\"key('j', '1')\"/>"
            + "<xsl:key name='j' use='name()' match=\"key('k', '1')\"/>"
            + "<xsl:template match='doc'><xsl:value-of select=\"key('k', 'x')\"/>"
            + "</xsl:template>");
    }

    /** No call to key() at all: a template rule's pattern is enough. */
    @Test
    public void templatePatternOnKeyMatchingItself() throws Exception {
        assertDynamicCycle("<xsl:key name='k' use='name()' match=\"key('k', '1')\"/>"
            + "<xsl:template match=\"key('k', '1')\">hit</xsl:template>");
    }

    @Test
    public void keyPatternsStillMatch() throws Exception {
        assertEquals("hit", transform("<xsl:key name='j' match='doc' use='@id'/>"
            + "<xsl:key name='k' match=\"key('j', '1')\" use='name()'/>"
            + "<xsl:template match=\"key('k', 'doc')\">hit</xsl:template>"));
    }
}
