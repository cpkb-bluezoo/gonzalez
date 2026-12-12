/*
 * CurrentFunctionTest.java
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

import static org.junit.Assert.assertEquals;

/**
 * Tests that current() in an expression of an instruction's content is the
 * item that the instruction gave the focus to, whether a node or not.
 *
 * <p>Each test writes pairs of the context item and current().
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class CurrentFunctionTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static final String DOCUMENT = "<doc><a/><b/></doc>";

    /** For a node. */
    private static final String NAMES =
        "<xsl:value-of select=\"concat(name(.), '/', name(current()), ' ')\"/>";

    /** For a value. */
    private static final String VALUES =
        "<xsl:value-of select=\"concat(string(.), '/', string(current()), ' ')\"/>";

    private String transform(String declarations, String content) throws Exception {
        String stylesheet = "<xsl:stylesheet version='3.0' "
            + "xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
            + "<xsl:output omit-xml-declaration='yes'/>" + declarations
            + "<xsl:template match='doc'>" + content + "</xsl:template>"
            + "</xsl:stylesheet>";
        TransformerFactory factory = new GonzalezTransformerFactory();
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "file");
        String systemId = new File(folder.getRoot(), "main.xsl").toURI().toString();
        Transformer transformer = factory.newTransformer(
            new StreamSource(bytes(stylesheet), systemId));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        transformer.transform(new StreamSource(bytes(DOCUMENT)), new StreamResult(out));
        return out.toString("UTF-8");
    }

    private String transform(String content) throws Exception {
        return transform("", content);
    }

    private static ByteArrayInputStream bytes(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    private void writeSource(String name, String text) throws Exception {
        OutputStream out = new FileOutputStream(new File(folder.getRoot(), name));
        try {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } finally {
            out.close();
        }
    }

    @Test
    public void iterateOverNodes() throws Exception {
        assertEquals("a/a b/b ",
            transform("<xsl:iterate select='*'>" + NAMES + "</xsl:iterate>"));
    }

    @Test
    public void iterateOverValues() throws Exception {
        assertEquals("x/x y/y ",
            transform("<xsl:iterate select=\"'x', 'y'\">" + VALUES + "</xsl:iterate>"));
    }

    @Test
    public void copySelect() throws Exception {
        assertEquals("<a>a/a </a>",
            transform("<xsl:copy select='a'>" + NAMES + "</xsl:copy>"));
    }

    @Test
    public void copySelectDocument() throws Exception {
        assertEquals("k/k ",
            transform("<xsl:variable name='v'><k/></xsl:variable><xsl:copy select='$v'>"
                + "<xsl:value-of select=\"concat(name(*), '/', name(current()/*), ' ')\"/>"
                + "</xsl:copy>"));
    }

    @Test
    public void sourceDocument() throws Exception {
        writeSource("in.xml", "<s/>");
        assertEquals("s/s",
            transform("<xsl:source-document href='in.xml' streamable='no'>"
                + "<xsl:value-of select=\"concat(name(*), '/', name(current()/*))\"/>"
                + "</xsl:source-document>"));
    }

    @Test
    public void streamedSourceDocument() throws Exception {
        writeSource("in.xml", "<s><t/></s>");
        assertEquals("t/t ",
            transform("<xsl:source-document href='in.xml' streamable='yes'>"
                + "<xsl:for-each select='s/t'>" + NAMES + "</xsl:for-each>"
                + "</xsl:source-document>"));
    }

    @Test
    public void groupByValues() throws Exception {
        assertEquals("x/x y/y ",
            transform("<xsl:for-each-group select=\"'x', 'y'\" group-by='string(current())'>"
                + VALUES + "</xsl:for-each-group>"));
    }

    @Test
    public void applyTemplatesToValues() throws Exception {
        assertEquals("x/x y/y ",
            transform("<xsl:template match='.' mode='v'>" + VALUES + "</xsl:template>",
                "<xsl:apply-templates select=\"'x', 'y'\" mode='v'/>"));
    }

    @Test
    public void applyTemplatesToOneValue() throws Exception {
        assertEquals("x/x ",
            transform("<xsl:template match='.' mode='v'>" + VALUES + "</xsl:template>",
                "<xsl:apply-templates select=\"'x'\" mode='v'/>"));
    }

    @Test
    public void mergeActionOverNodes() throws Exception {
        assertEquals("a/a b/b ",
            transform("<xsl:merge><xsl:merge-source select='*'>"
                + "<xsl:merge-key select='name(current())'/></xsl:merge-source>"
                + "<xsl:merge-action>" + NAMES + "</xsl:merge-action></xsl:merge>"));
    }

    @Test
    public void mergeActionOverValues() throws Exception {
        assertEquals("x/x y/y ",
            transform("<xsl:merge><xsl:merge-source select=\"'x', 'y'\">"
                + "<xsl:merge-key select='string(current())'/></xsl:merge-source>"
                + "<xsl:merge-action>" + VALUES + "</xsl:merge-action></xsl:merge>"));
    }

    /** A node gets the focus inside an iteration over values. */
    @Test
    public void nodesWithinValues() throws Exception {
        assertEquals("a/a a/a <a>a/a </a>",
            transform("<xsl:variable name='d' select='.'/><xsl:for-each select=\"'x'\">"
                + "<xsl:iterate select='$d/a'>" + NAMES + "</xsl:iterate>"
                + "<xsl:for-each-group select='$d/a' group-by='1'>" + NAMES
                + "</xsl:for-each-group>"
                + "<xsl:copy select='$d/a'>" + NAMES + "</xsl:copy>"
                + "</xsl:for-each>"));
    }

    @Test
    public void accumulatorRule() throws Exception {
        assertEquals("a ab ",
            transform("<xsl:accumulator name='n' initial-value=\"''\">"
                + "<xsl:accumulator-rule match='a|b' select='concat($value, name(current()))'/>"
                + "</xsl:accumulator><xsl:mode use-accumulators='#all'/>",
                "<xsl:for-each select='*'>"
                + "<xsl:value-of select=\"concat(accumulator-after('n'), ' ')\"/>"
                + "</xsl:for-each>"));
    }

    private String transformFunction(String innerDeclarations, String arguments)
            throws Exception {
        writeSource("inner.xsl", "<xsl:stylesheet version='3.0' "
            + "xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>" + innerDeclarations
            + "</xsl:stylesheet>");
        return transform("<xsl:variable name='d' select='.'/><xsl:value-of select=\"transform("
            + "map{'stylesheet-location': 'inner.xsl', 'delivery-format': 'serialized', "
            + arguments + "})?output\"/>");
    }

    @Test
    public void transformFunctionOverValues() throws Exception {
        String output = transformFunction(
            "<xsl:output omit-xml-declaration='yes'/>"
            + "<xsl:template match='.'>" + VALUES + "</xsl:template>",
            "'initial-match-selection': ('x', 'y')");
        assertEquals("x/x y/y ", output);
    }

    @Test
    public void transformFunctionInitialTemplate() throws Exception {
        String output = transformFunction(
            "<xsl:output omit-xml-declaration='yes'/>"
            + "<xsl:template name='go'>" + NAMES + "</xsl:template>",
            "'initial-template': QName('', 'go'), 'source-node': $d/a");
        assertEquals("a/a ", output);
    }
}
