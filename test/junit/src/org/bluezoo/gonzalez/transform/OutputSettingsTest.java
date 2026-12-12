/*
 * OutputSettingsTest.java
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
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import javax.xml.XMLConstants;
import javax.xml.transform.Templates;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * Tests the xsl:output settings for the document type declaration, CDATA
 * sections and the standalone declaration, and how several xsl:output
 * declarations add up.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class OutputSettingsTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static final String OMIT = "<xsl:output omit-xml-declaration='yes'/>";

    private void write(String name, String declarations) throws IOException {
        OutputStream out = new FileOutputStream(new File(folder.getRoot(), name));
        try {
            out.write(stylesheet(declarations).getBytes(StandardCharsets.UTF_8));
        } finally {
            out.close();
        }
    }

    private static String stylesheet(String declarations) {
        return "<xsl:stylesheet version='3.0' "
            + "xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>" + declarations
            + "</xsl:stylesheet>";
    }

    private static String template(String body) {
        return "<xsl:template match='/'>" + body + "</xsl:template>";
    }

    private Templates compile(String declarations) throws Exception {
        TransformerFactory factory = new GonzalezTransformerFactory();
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "file");
        factory.setAttribute("http://www.nongnu.org/gonzalez/properties/access-external-output",
            "file");
        String systemId = new File(folder.getRoot(), "main.xsl").toURI().toString();
        return factory.newTemplates(new StreamSource(new ByteArrayInputStream(
            stylesheet(declarations).getBytes(StandardCharsets.UTF_8)), systemId));
    }

    private static String apply(Transformer transformer) throws Exception {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        transformer.transform(new StreamSource(new ByteArrayInputStream(
            "<doc/>".getBytes(StandardCharsets.UTF_8))), new StreamResult(result));
        return new String(result.toByteArray(), StandardCharsets.UTF_8);
    }

    private String run(String declarations) throws Exception {
        return apply(compile(declarations).newTransformer());
    }

    // ===== Document type declaration =====

    @Test
    public void doctypeSystem() throws Exception {
        assertEquals("<!DOCTYPE out SYSTEM \"out.dtd\"><out/>",
            run(OMIT + "<xsl:output doctype-system='out.dtd'/>" + template("<out/>")));
    }

    @Test
    public void doctypePublicAndSystem() throws Exception {
        assertEquals("<!DOCTYPE p:out PUBLIC \"-//X//Y\" \"out.dtd\"><p:out xmlns:p=\"urn:p\"/>",
            run("<xsl:output omit-xml-declaration='yes' doctype-public='-//X//Y' "
                + "doctype-system='out.dtd'/>" + template("<p:out xmlns:p='urn:p'/>")));
    }

    @Test
    public void doctypeGoesBeforeTheFirstElement() throws Exception {
        assertEquals("<!--c--><!DOCTYPE out SYSTEM \"out.dtd\"><out><out/></out>",
            run("<xsl:output omit-xml-declaration='yes' doctype-system='out.dtd'/>"
                + template("<xsl:comment>c</xsl:comment><out><out/></out>")));
    }

    @Test
    public void publicIdentifierAloneIsForHtmlOnly() throws Exception {
        assertEquals("<out/>", run("<xsl:output omit-xml-declaration='yes' "
            + "doctype-public='-//X//Y'/>" + template("<out/>")));
        String html = run("<xsl:output method='html' indent='no' doctype-public='-//X//Y'/>"
            + template("<html/>"));
        assertEquals(html, true, html.startsWith("<!DOCTYPE html PUBLIC \"-//X//Y\">"));
    }

    @Test
    public void doctypeHasItsOwnLineWhenIndenting() throws Exception {
        assertEquals("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!DOCTYPE a SYSTEM \"a.dtd\">\n<a/>",
            run("<xsl:output indent='yes' doctype-system='a.dtd'/>" + template("<a/>")));
        assertEquals("<!DOCTYPE a SYSTEM \"a.dtd\">\n<a/>", run("<xsl:output indent='yes' "
            + "omit-xml-declaration='yes' doctype-system='a.dtd'/>" + template("<a/>")));
    }

    // ===== CDATA sections =====

    private static final String CDATA_A =
        "<xsl:output omit-xml-declaration='yes' cdata-section-elements='a'/>";

    @Test
    public void cdataSectionElements() throws Exception {
        assertEquals("<out x=\"&lt;\"><a x=\"&lt;\"><![CDATA[x<y]]><b>x&lt;y</b>"
            + "<![CDATA[&]]><!--<--></a><b>x&lt;y</b></out>",
            run(CDATA_A + template("<out x='&lt;'><a x='&lt;'>x&lt;y<b>x&lt;y</b>&amp;"
                + "<xsl:comment>&lt;</xsl:comment></a><b>x&lt;y</b></out>")));
    }

    @Test
    public void cdataSectionElementNamesAreQualified() throws Exception {
        assertEquals("<out xmlns=\"urn:d\"><a><![CDATA[<]]></a><a xmlns=\"\">&lt;</a></out>",
            run("<xsl:output omit-xml-declaration='yes' xmlns='urn:d' cdata-section-elements='a'/>"
                + template("<out xmlns='urn:d'><a>&lt;</a><a xmlns=''>&lt;</a></out>")));
        assertEquals("<p:a xmlns:p=\"urn:d\"><![CDATA[<]]></p:a>",
            run("<xsl:output omit-xml-declaration='yes' xmlns:q='urn:d' "
                + "cdata-section-elements='q:a'/>"
                + template("<p:a xmlns:p='urn:d'>&lt;</p:a>")));
    }

    /** Text nodes written one after another share a section. */
    @Test
    public void cdataEndDelimiterIsDivided() throws Exception {
        assertEquals("<a><![CDATA[x]]]]><![CDATA[>y]]></a>", run(CDATA_A + template(
            "<a><xsl:value-of select=\"'x]'\"/><xsl:value-of select=\"']'\"/>"
            + "<xsl:value-of select=\"'>y'\"/></a>")));
    }

    /** What a CDATA section cannot hold is written between sections. */
    @Test
    public void cdataAroundWhatNeedsAReference() throws Exception {
        assertEquals("<a><![CDATA[x]]>&#13;<![CDATA[y]]>&#233;<![CDATA[z]]></a>",
            run("<xsl:output encoding='US-ASCII'/>" + CDATA_A
                + template("<a>x&#13;y&#233;z</a>")));
    }

    @Test
    public void emptyElementHasNoSection() throws Exception {
        assertEquals("<a/>", run(CDATA_A + template("<a><xsl:value-of select=\"''\"/></a>")));
    }

    // ===== Standalone =====

    @Test
    public void standalone() throws Exception {
        String[][] values = {
            { "yes", " standalone=\"yes\"" }, { "true", " standalone=\"yes\"" },
            { "no", " standalone=\"no\"" }, { "0", " standalone=\"no\"" }, { "omit", "" }
        };
        for (int i = 0; i < values.length; i++) {
            assertEquals("<?xml version=\"1.0\" encoding=\"UTF-8\"" + values[i][1] + "?><out/>",
                run("<xsl:output standalone='" + values[i][0] + "'/>" + template("<out/>")));
        }
    }

    // ===== Several declarations =====

    @Test
    public void declarationsAddUp() throws Exception {
        assertEquals("<!DOCTYPE a SYSTEM \"a.dtd\"><a><![CDATA[<]]><b><![CDATA[<]]></b></a>",
            run(CDATA_A + "<xsl:output doctype-system='a.dtd'/>"
                + "<xsl:output cdata-section-elements='b'/>"
                + template("<a>&lt;<b>&lt;</b></a>")));
    }

    @Test
    public void importedSettingsApplyUnlessOverridden() throws Exception {
        write("imp.xsl", "<xsl:output method='xml' omit-xml-declaration='yes' "
            + "doctype-system='imported.dtd' cdata-section-elements='b'/>");
        String body = template("<a><b>&lt;</b></a>");
        assertEquals("<!DOCTYPE a SYSTEM \"imported.dtd\"><a><b><![CDATA[<]]></b></a>",
            run("<xsl:import href='imp.xsl'/>" + body));
        assertEquals("<!DOCTYPE a SYSTEM \"main.dtd\"><a><b><![CDATA[<]]></b></a>",
            run("<xsl:import href='imp.xsl'/><xsl:output doctype-system='main.dtd'/>" + body));
        write("later.xsl", "<xsl:output doctype-system='later.dtd'/>");
        assertEquals("<!DOCTYPE a SYSTEM \"later.dtd\"><a><b><![CDATA[<]]></b></a>",
            run("<xsl:import href='imp.xsl'/><xsl:import href='later.xsl'/>" + body));
    }

    @Test
    public void importedMethodIsKept() throws Exception {
        write("imp.xsl", "<xsl:output method='text'/>");
        assertEquals("t", run("<xsl:import href='imp.xsl'/><xsl:output encoding='UTF-8'/>"
            + template("<a>t</a>")));
    }

    @Test
    public void includedSettingsApply() throws Exception {
        write("inc.xsl", "<xsl:output doctype-system='included.dtd'/>");
        assertEquals("<!DOCTYPE a SYSTEM \"included.dtd\"><a/>",
            run("<xsl:include href='inc.xsl'/>" + OMIT + template("<a/>")));
    }

    @Test
    public void namedDeclarationIsNotTheDefault() throws Exception {
        assertEquals("<a/>", run(OMIT + "<xsl:output name='t' method='text' "
            + "doctype-system='t.dtd'/>" + template("<a/>")));
    }

    /** A reference in any declaration is checked, not only in the last. */
    @Test
    public void undeclaredCharacterMapIsAnError() {
        try {
            compile("<xsl:output use-character-maps='none'/>" + OMIT + template("<a/>"));
            fail();
        } catch (Exception e) {
            StringBuilder messages = new StringBuilder();
            for (Throwable t = e; t != null; t = t.getCause()) {
                messages.append(t.getMessage()).append('\n');
            }
            assertEquals(messages.toString(), true, messages.toString().contains("XTSE1590"));
        }
    }

    // ===== Result documents =====

    private String secondary(String name) throws IOException {
        return new String(Files.readAllBytes(new File(folder.getRoot(), name).toPath()),
            StandardCharsets.UTF_8);
    }

    @Test
    public void resultDocumentUsesItsFormat() throws Exception {
        String base = folder.getRoot().toURI().toString();
        run(OMIT + "<xsl:output doctype-system='main.dtd'/>"
            + "<xsl:output xmlns:f='urn:f' name='f:x' omit-xml-declaration='yes' "
            + "doctype-system='x.dtd' cdata-section-elements='a' standalone='omit'/>"
            + template("<xsl:result-document href='" + base + "one.xml' format='g:x' "
                + "xmlns:g='urn:f'><a>&lt;</a></xsl:result-document>"
                + "<xsl:result-document href='" + base + "two.xml'><a>&lt;</a>"
                + "</xsl:result-document>"));
        assertEquals("<!DOCTYPE a SYSTEM \"x.dtd\"><a xmlns:g=\"urn:f\"><![CDATA[<]]></a>", secondary("one.xml"));
        assertEquals("<!DOCTYPE a SYSTEM \"main.dtd\"><a>&lt;</a>", secondary("two.xml"));
    }

    // ===== Through JAXP =====

    @Test
    public void reportedByGetOutputProperties() throws Exception {
        Templates templates = compile("<xsl:output xmlns:q='urn:q' standalone='no' "
            + "cdata-section-elements='q:a'/><xsl:output cdata-section-elements='b'/>");
        assertEquals("no", templates.getOutputProperties().getProperty("standalone"));
        assertEquals("b {urn:q}a",
            templates.getOutputProperties().getProperty("cdata-section-elements"));
        Transformer transformer = templates.newTransformer();
        assertEquals("b {urn:q}a", transformer.getOutputProperty("cdata-section-elements"));
    }

    @Test
    public void setOnATransformer() throws Exception {
        Transformer identity = new GonzalezTransformerFactory().newTransformer();
        identity.setOutputProperty("omit-xml-declaration", "yes");
        identity.setOutputProperty("doctype-system", "i.dtd");
        identity.setOutputProperty("cdata-section-elements", "doc {urn:q}a");
        assertEquals("<!DOCTYPE doc SYSTEM \"i.dtd\"><doc/>", apply(identity));
        Transformer overridden = compile(CDATA_A + template("<a>&lt;</a>")).newTransformer();
        overridden.setOutputProperty("cdata-section-elements", "");
        assertEquals("<a>&lt;</a>", apply(overridden));
    }
}
