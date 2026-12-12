/*
 * SerializationErrorTest.java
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

import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests the errors that XSLT and XQuery Serialization requires for output
 * that cannot be produced as asked.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class SerializationErrorTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static Transformer compile(String output, String body) throws Exception {
        String stylesheet = "<xsl:stylesheet version='3.0' "
            + "xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>" + output
            + "<xsl:template match='/'>" + body + "</xsl:template></xsl:stylesheet>";
        TransformerFactory factory = new GonzalezTransformerFactory();
        factory.setAttribute("http://www.nongnu.org/gonzalez/properties/access-external-output",
            "file");
        return factory.newTransformer(new StreamSource(
            new ByteArrayInputStream(stylesheet.getBytes(StandardCharsets.UTF_8))));
    }

    private static String apply(Transformer transformer) throws Exception {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        transformer.transform(new StreamSource(new ByteArrayInputStream(
            "<doc/>".getBytes(StandardCharsets.UTF_8))), new StreamResult(result));
        return new String(result.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void assertError(String code, String output, String body) {
        try {
            String written = apply(compile("<xsl:output " + output + "/>", body));
            fail(code + " not raised for " + output + ": " + written);
        } catch (Exception e) {
            StringBuilder messages = new StringBuilder();
            for (Throwable t = e; t != null; t = t.getCause()) {
                messages.append(t.getMessage()).append('\n');
            }
            assertTrue(messages.toString(), messages.toString().contains(code));
        }
    }

    private static void assertWritten(String output, String body) throws Exception {
        apply(compile("<xsl:output " + output + "/>", body));
    }

    private static final String DOC = "<doc>hello</doc>";

    @Test
    public void unsupportedEncoding() {
        String[] methods = { "xml", "xhtml", "html", "text" };
        for (int i = 0; i < methods.length; i++) {
            assertError("SESU0007", "method='" + methods[i] + "' encoding='XXX-xx'", DOC);
        }
        assertError("SESU0007", "encoding='not a name'", DOC);
    }

    @Test
    public void unsupportedNormalizationForm() throws Exception {
        String[] methods = { "xml", "xhtml", "html", "text" };
        for (int i = 0; i < methods.length; i++) {
            assertError("SESU0011", "method='" + methods[i] + "' normalization-form='ABC'", DOC);
        }
        assertError("SESU0011", "normalization-form='fully-normalized'", DOC);
        assertWritten("normalization-form='NFC'", DOC);
        assertWritten("normalization-form='none'", DOC);
    }

    @Test
    public void unsupportedHtmlVersion() throws Exception {
        assertError("SESU0013", "method='html' version='0.0'", DOC);
        assertError("SESU0013", "method='html' html-version='9'", DOC);
        String[] versions = { "1.0", "4.0", "4.01", "5", "5.0" };
        for (int i = 0; i < versions.length; i++) {
            assertWritten("method='html' version='" + versions[i] + "'", DOC);
        }
        // html-version is the one that counts, when both are given
        assertWritten("method='html' version='9' html-version='5'", DOC);
    }

    @Test
    public void omittedDeclarationThatWasNeeded() throws Exception {
        assertError("SEPM0009", "omit-xml-declaration='yes' standalone='yes'", DOC);
        assertError("SEPM0009", "omit-xml-declaration='yes' standalone='no'", DOC);
        assertError("SEPM0009", "method='xhtml' omit-xml-declaration='yes' standalone='no'", DOC);
        assertError("SEPM0009",
            "omit-xml-declaration='yes' version='1.1' doctype-system='out.dtd'", DOC);
        assertWritten("omit-xml-declaration='yes' standalone='omit'", DOC);
        assertWritten("omit-xml-declaration='yes' doctype-system='out.dtd'", DOC);
        assertWritten("omit-xml-declaration='yes' version='1.1'", DOC);
    }

    @Test
    public void undeclarePrefixesNeedsXml11() throws Exception {
        assertError("SEPM0010", "undeclare-prefixes='yes' version='1.0'", DOC);
        assertError("SEPM0010", "undeclare-prefixes='yes'", DOC);
        assertWritten("undeclare-prefixes='yes' version='1.1'", DOC);
        assertWritten("undeclare-prefixes='no'", DOC);
    }

    /** A doctype or standalone declaration says that this is a whole document. */
    @Test
    public void notADocument() throws Exception {
        String[] outputs = { "standalone='yes'", "standalone='no'", "doctype-system='out.dtd'" };
        String[] bodies = { "<a/><b/>", "text<a/>", "<a/>text", "<xsl:text> </xsl:text><a/>" };
        for (int i = 0; i < outputs.length; i++) {
            for (int j = 0; j < bodies.length; j++) {
                assertError("SEPM0004", outputs[i], bodies[j]);
            }
            assertWritten(outputs[i], "<xsl:comment>c</xsl:comment><a><b/><b/>t</a>"
                + "<xsl:processing-instruction name='p'/><xsl:value-of select=\"''\"/>");
        }
        assertWritten("standalone='omit'", "<a/>text<b/>");
    }

    @Test
    public void controlCharactersInHtml4() throws Exception {
        String html4 = "method='html' html-version='4.01'";
        assertError("SERE0014", html4, "<doc>&#x9f;</doc>");
        assertError("SERE0014", html4, "<doc a='&#x80;'/>");
        assertError("SERE0014", "method='html' version='4.0'", "<script>&#x7f;</script>");
        assertWritten(html4, "<doc a='&#xa0;'>&#9;&#10;&#xa0;</doc>");
        assertWritten("method='xml'", "<doc>&#x9f;</doc>");
    }

    /** HTML 5, the default, writes them as references. */
    @Test
    public void controlCharactersInHtml5() throws Exception {
        String[] outputs = { "method='html'", "method='html' version='5.0'",
            "method='html' version='1.0'" };
        for (int i = 0; i < outputs.length; i++) {
            String written = apply(compile("<xsl:output " + outputs[i] + "/>",
                "<doc a='&#x80;'>&#x9f;</doc>"));
            assertTrue(written, written.contains("a=\"&#128;\""));
            assertTrue(written, written.contains(">&#159;<"));
        }
    }

    @Test
    public void instructionThatWouldEndEarlyInHtml() throws Exception {
        String start = "<doc><xsl:processing-instruction name='p'>";
        String end = "</xsl:processing-instruction></doc>";
        assertError("SERE0015", "method='html'", start + "a&gt;b" + end);
        assertWritten("method='html'", start + "a b" + end);
        assertWritten("method='xml'", start + "a&gt;b" + end);
    }

    @Test
    public void resultDocumentsAreCheckedBeforeTheyAreCreated() throws Exception {
        File target = new File(folder.getRoot(), "out.xml");
        try {
            apply(compile("", "<xsl:result-document href='" + target.toURI()
                + "' encoding='XXX-xx'><a/></xsl:result-document>"));
            fail();
        } catch (Exception e) {
            assertFalse(target.exists());
        }
    }

    /** An identity transform follows JAXP, where this combination is usual. */
    @Test
    public void identityTransformIsNotChecked() throws Exception {
        Transformer identity = new GonzalezTransformerFactory().newTransformer();
        identity.setOutputProperty("omit-xml-declaration", "yes");
        identity.setOutputProperty("standalone", "no");
        assertEquals("<doc/>", apply(identity));
    }

    @Test
    public void setOnATransformer() throws Exception {
        Transformer transformer = compile("", DOC);
        transformer.setOutputProperty("encoding", "XXX-xx");
        try {
            apply(transformer);
            fail();
        } catch (Exception e) {
            assertTrue(e.getMessage(), e.getMessage().contains("SESU0007"));
        }
    }
}
