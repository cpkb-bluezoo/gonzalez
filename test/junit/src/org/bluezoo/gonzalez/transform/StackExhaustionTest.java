/*
 * StackExhaustionTest.java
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
import java.util.concurrent.Callable;

import javax.xml.transform.Templates;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.sax.SAXTransformerFactory;
import javax.xml.transform.sax.TemplatesHandler;
import javax.xml.transform.sax.TransformerHandler;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.junit.Test;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLFilter;
import org.xml.sax.helpers.DefaultHandler;

import org.bluezoo.gonzalez.Parser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests that a transformation which needs more stack than its thread has
 * fails with an exception that says so, not with a StackOverflowError.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class StackExhaustionTest {

    private static final String XSL = "xmlns:xsl='http://www.w3.org/1999/XSL/Transform' version='3.0'";

    private static final String IDENTITY = "<xsl:stylesheet " + XSL + ">"
        + "<xsl:output omit-xml-declaration='yes'/>"
        + "<xsl:template match='@*|node()'><xsl:copy>"
        + "<xsl:apply-templates select='@*|node()'/></xsl:copy></xsl:template></xsl:stylesheet>";

    private static final String RUNAWAY = "<xsl:stylesheet " + XSL + ">"
        + "<xsl:template match='/' name='again'><out><xsl:call-template name='again'/></out>"
        + "</xsl:template></xsl:stylesheet>";

    /** Within the parser's default limit on element depth, but more than a small stack holds. */
    private static final String DEEP = repeat("<a>", 999) + repeat("</a>", 999);

    private static final int SMALL_STACK = 256 * 1024;

    @Test
    public void deepDocument() throws Exception {
        final Templates templates = compile(IDENTITY);
        assertTooDeep(TransformerException.class, new Callable<Object>() {
            @Override
            public Object call() throws Exception {
                return transform(templates, DEEP);
            }
        });
        // The compiled stylesheet is none the worse for it
        assertEquals("<b>c</b>", transform(templates, "<b>c</b>"));
    }

    @Test
    public void stylesheetThatRecursesWithoutEnd() throws Exception {
        final Templates templates = compile(RUNAWAY);
        assertTooDeep(TransformerException.class, new Callable<Object>() {
            @Override
            public Object call() throws Exception {
                return transform(templates, "<a/>");
            }
        });
    }

    @Test
    public void transformerHandler() throws Exception {
        final Templates templates = compile(IDENTITY);
        assertTooDeep(SAXException.class, new Callable<Object>() {
            @Override
            public Object call() throws Exception {
                TransformerHandler handler = factory().newTransformerHandler(templates);
                handler.setResult(new StreamResult(new ByteArrayOutputStream()));
                Parser parser = new Parser();
                parser.setContentHandler(handler);
                parser.parse(source(DEEP));
                return null;
            }
        });
    }

    @Test
    public void xmlFilter() throws Exception {
        final Templates templates = compile(IDENTITY);
        assertTooDeep(SAXException.class, new Callable<Object>() {
            @Override
            public Object call() throws Exception {
                XMLFilter filter = factory().newXMLFilter(templates);
                filter.setParent(new Parser());
                filter.setContentHandler(new DefaultHandler());
                filter.parse(source(DEEP));
                return null;
            }
        });
    }

    /** A stylesheet whose expression is nested too deeply to be compiled. */
    private static final String NESTED_EXPRESSION = "<xsl:stylesheet " + XSL + ">"
        + "<xsl:template match='/'><xsl:value-of select='1" + repeat("+1", 20000)
        + "'/></xsl:template></xsl:stylesheet>";

    @Test
    public void compilation() throws Exception {
        assertTooDeep(TransformerConfigurationException.class, new Callable<Object>() {
            @Override
            public Object call() throws Exception {
                return compile(NESTED_EXPRESSION);
            }
        });
    }

    @Test
    public void compilationThroughATemplatesHandler() throws Exception {
        assertTooDeep(Exception.class, new Callable<Object>() {
            @Override
            public Object call() throws Exception {
                TemplatesHandler handler = factory().newTemplatesHandler();
                Parser parser = new Parser();
                parser.setFeature("http://xml.org/sax/features/namespaces", true);
                parser.setContentHandler(handler);
                parser.parse(source(NESTED_EXPRESSION));
                return handler.getTemplates();
            }
        });
    }

    /** A handler for errors in the stylesheet cannot catch this one. */
    @Test
    public void tryDoesNotSwallowIt() throws Exception {
        final Templates templates = compile("<xsl:stylesheet " + XSL + ">"
            + "<xsl:template match='/' name='again'><out><xsl:try><xsl:call-template name='again'/>"
            + "<xsl:catch errors='*'>caught</xsl:catch></xsl:try></out></xsl:template></xsl:stylesheet>");
        assertTooDeep(TransformerException.class, new Callable<Object>() {
            @Override
            public Object call() throws Exception {
                return transform(templates, "<a/>");
            }
        });
    }

    // ===== Helpers =====

    /** Runs on a small stack, expecting an exception of the given type. */
    private static void assertTooDeep(Class<? extends Exception> type, final Callable<Object> task)
            throws InterruptedException {
        final Throwable[] thrown = new Throwable[1];
        Thread thread = new Thread(null, new Runnable() {
            @Override
            public void run() {
                try {
                    task.call();
                } catch (Throwable e) {
                    thrown[0] = e;
                }
            }
        }, "small-stack", SMALL_STACK);
        thread.start();
        thread.join();
        if (thrown[0] == null) {
            fail("expected to run out of stack");
        }
        assertTrue(String.valueOf(thrown[0]), type.isInstance(thrown[0]));
        String message = String.valueOf(thrown[0].getMessage());
        assertTrue(message, message.contains("nested too deeply"));
    }

    private static SAXTransformerFactory factory() {
        return new GonzalezTransformerFactory();
    }

    private static Templates compile(String stylesheet) throws TransformerConfigurationException {
        return factory().newTemplates(new StreamSource(bytes(stylesheet)));
    }

    private static String transform(Templates templates, String document) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        templates.newTransformer().transform(new StreamSource(bytes(document)), new StreamResult(out));
        return out.toString("UTF-8");
    }

    private static ByteArrayInputStream bytes(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    private static InputSource source(String text) {
        return new InputSource(bytes(text));
    }

    private static String repeat(String unit, int count) {
        StringBuilder sb = new StringBuilder(unit.length() * count);
        for (int i = 0; i < count; i++) {
            sb.append(unit);
        }
        return sb.toString();
    }
}
