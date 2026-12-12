/*
 * ExternalAccessTest.java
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
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Gonzalez.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.bluezoo.gonzalez.transform;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicInteger;

import javax.xml.transform.Templates;
import javax.xml.transform.Transformer;
import javax.xml.transform.sax.SAXSource;
import javax.xml.transform.sax.TemplatesHandler;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.bluezoo.gonzalez.Parser;
import org.bluezoo.gonzalez.transform.compiler.PackageResolver;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.xml.sax.InputSource;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * A stylesheet may reach outside itself only as far as the factory's
 * settings allow. By default they allow nothing: no file or network reads,
 * no result documents written to disk and no view of the environment.
 *
 * <p>Each case is run twice, refused under the defaults and then working
 * once allowed, so that a stylesheet that fails for another reason does not
 * count as refused.
 */
public class ExternalAccessTest {

    private static final String STYLESHEET_ACCESS =
        "http://javax.xml.XMLConstants/property/accessExternalStylesheet";
    private static final String OUTPUT_ACCESS =
        "http://www.nongnu.org/gonzalez/properties/access-external-output";
    private static final String SECURE_PROCESSING =
        "http://javax.xml.XMLConstants/feature/secure-processing";

    private File dir;
    private String xmlUri;
    private String textUri;
    private ServerSocket server;
    private final AtomicInteger requests = new AtomicInteger();
    private volatile String redirectTo;

    @Before
    public void setUp() throws Exception {
        dir = File.createTempFile("access", "");
        dir.delete();
        dir.mkdirs();
        xmlUri = write("data.xml", "<s>CANARY</s>");
        textUri = write("data.txt", "CANARY");
        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                serve();
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    @After
    public void tearDown() throws IOException {
        server.close();
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                file.delete();
            }
        }
        dir.delete();
    }

    // ---- reading at run time ----

    @Test
    public void documentFunction() throws Exception {
        assertReadNeedsFileAccess(valueOf("document('" + xmlUri + "')"));
    }

    @Test
    public void documentFunctionWithUriFromInput() throws Exception {
        String xslt = sheet("", valueOf("document(string(/a/@href))"));
        String input = "<a href='" + xmlUri + "'/>";
        assertRefused(factory(), xslt, input);
        assertEquals("CANARY", run(allowing("file"), xslt, input));
    }

    @Test
    public void docFunction() throws Exception {
        assertReadNeedsFileAccess(valueOf("doc('" + xmlUri + "')"));
    }

    @Test
    public void docAvailable() throws Exception {
        assertAvailability("doc-available('" + xmlUri + "')");
    }

    @Test
    public void unparsedText() throws Exception {
        assertReadNeedsFileAccess(valueOf("unparsed-text('" + textUri + "')"));
    }

    @Test
    public void unparsedTextByPlainPath() throws Exception {
        String path = new File(dir, "data.txt").getAbsolutePath();
        assertReadNeedsFileAccess(valueOf("unparsed-text('" + path + "')"));
    }

    @Test
    public void unparsedTextLines() throws Exception {
        assertReadNeedsFileAccess(valueOf("unparsed-text-lines('" + textUri + "')"));
    }

    @Test
    public void unparsedTextAvailable() throws Exception {
        assertAvailability("unparsed-text-available('" + textUri + "')");
    }

    @Test
    public void sourceDocument() throws Exception {
        assertReadNeedsFileAccess("<xsl:source-document href='" + xmlUri
            + "' streamable='no'><xsl:value-of select='.'/></xsl:source-document>");
    }

    @Test
    public void streamableSourceDocument() throws Exception {
        assertReadNeedsFileAccess("<xsl:source-document href='" + xmlUri
            + "' streamable='yes'><xsl:value-of select='.'/></xsl:source-document>");
    }

    @Test
    public void stream() throws Exception {
        assertReadNeedsFileAccess("<xsl:stream href='" + xmlUri
            + "'><xsl:value-of select='.'/></xsl:stream>");
    }

    @Test
    public void merge() throws Exception {
        assertReadNeedsFileAccess("<xsl:merge>"
            + "<xsl:merge-source for-each-source=\"'" + xmlUri + "'\" select='s'>"
            + "<xsl:merge-key select='string(.)'/></xsl:merge-source>"
            + "<xsl:merge-action><xsl:value-of select='current-merge-group()'/></xsl:merge-action>"
            + "</xsl:merge>");
    }

    @Test
    public void transformFunction() throws Exception {
        String inner = write("inner.xsl", sheet("",
            valueOf("doc('" + xmlUri + "')")));
        String body = "<xsl:value-of select=\"transform(map{"
            + "'stylesheet-location':'" + inner + "',"
            + "'source-node':/})?output\"/>";
        // refused, both to load the stylesheet and, within it, the document
        assertReadNeedsFileAccess(body);
    }

    @Test
    public void nothingIsFetchedByDefault() throws Exception {
        String url = url();
        String[] bodies = {
            valueOf("doc('" + url + "')"),
            valueOf("document('" + url + "')"),
            valueOf("doc-available('" + url + "')"),
            valueOf("unparsed-text('" + url + "')"),
            valueOf("unparsed-text-available('" + url + "')"),
            valueOf("unparsed-text-lines('" + url + "')"),
            "<xsl:source-document href='" + url + "'><xsl:copy-of select='.'/></xsl:source-document>",
            "<xsl:stream href='" + url + "'><xsl:copy-of select='.'/></xsl:stream>"
        };
        for (String body : bodies) {
            attempt(factory(), sheet("", body), "<a/>");
            assertEquals(body, 0, requests.get());
        }
    }

    @Test
    public void fileAccessDoesNotAllowNetwork() throws Exception {
        attempt(allowing("file"), sheet("", valueOf("doc('" + url() + "')")), "<a/>");
        attempt(allowing("file"), sheet("", valueOf("unparsed-text('" + url() + "')")), "<a/>");
        assertEquals(0, requests.get());
    }

    @Test
    public void networkAccessDoesNotAllowPlainPaths() throws Exception {
        String path = new File(dir, "data.txt").getAbsolutePath();
        String xslt = sheet("", valueOf("unparsed-text('" + path + "')"));
        assertRefused(allowing("http"), xslt, "<a/>");
    }

    @Test
    public void redirectCannotLeaveTheAllowedProtocols() throws Exception {
        redirectTo = textUri;
        String xslt = sheet("", valueOf("unparsed-text('" + url() + "')"));
        assertRefused(allowing("http"), xslt, "<a/>");
        assertTrue("the first request is allowed", requests.get() > 0);
    }

    @Test
    public void cachedDocumentIsStillRefused() throws Exception {
        String xslt = sheet("", valueOf("doc('" + xmlUri + "')"));
        assertEquals("CANARY", run(allowing("file"), xslt, "<a/>"));
        assertRefused(factory(), xslt, "<a/>");
    }

    // ---- reading at compile time ----

    @Test
    public void staticExpression() throws Exception {
        String xslt = sheet("<xsl:variable name='v' static='yes' select=\""
            + "if (doc-available('" + xmlUri + "')) then 'read' else 'refused'\"/>",
            valueOf("$v"));
        assertEquals("refused", run(factory(), xslt, "<a/>"));
        assertEquals("read", run(allowing("file"), xslt, "<a/>"));
    }

    @Test
    public void staticUnparsedText() throws Exception {
        String xslt = sheet("<xsl:variable name='v' static='yes' select=\""
            + "if (unparsed-text-available('" + textUri + "')) "
            + "then unparsed-text('" + textUri + "') else 'refused'\"/>",
            valueOf("$v"));
        assertEquals("refused", run(factory(), xslt, "<a/>"));
        assertEquals("CANARY", run(allowing("file"), xslt, "<a/>"));
    }

    @Test
    public void importSchema() throws Exception {
        String xslt = sheet("<xsl:import-schema schema-location='" + url() + "'/>", "");
        attempt(factory(), xslt, "<a/>");
        assertEquals(0, requests.get());
    }

    @Test
    public void schemaIncludedByAnImportedSchema() throws Exception {
        String schema = write("outer.xsd",
            "<xs:schema xmlns:xs='http://www.w3.org/2001/XMLSchema'>"
            + "<xs:include schemaLocation='" + url() + "'/></xs:schema>");
        String xslt = sheet("<xsl:import-schema schema-location='" + schema + "'/>", "");
        attempt(allowing("file"), xslt, "<a/>");
        assertEquals(0, requests.get());
    }

    @Test
    public void parameterDocument() throws Exception {
        String params = write("params.xml",
            "<output:serialization-parameters"
            + " xmlns:output='http://www.w3.org/2010/xslt-xquery-serialization'>"
            + "<output:method value='text'/></output:serialization-parameters>");
        String xslt = "<xsl:stylesheet version='3.0'"
            + " xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
            + "<xsl:output parameter-document='" + params + "'/>"
            + "<xsl:template match='/'><out>text</out></xsl:template>"
            + "</xsl:stylesheet>";
        String refused = attempt(factory(), xslt, "<a/>");
        assertFalse(refused, "text".equals(refused));
        assertEquals("text", run(allowing("file"), xslt, "<a/>"));
    }

    @Test
    public void parameterDocumentMayNotUseExternalEntities() throws Exception {
        String params = write("params.xml",
            "<!DOCTYPE p [<!ENTITY e SYSTEM '" + url() + "'>]>"
            + "<output:serialization-parameters"
            + " xmlns:output='http://www.w3.org/2010/xslt-xquery-serialization'>"
            + "&e;</output:serialization-parameters>");
        String xslt = sheet("<xsl:output parameter-document='" + params + "'/>", "");
        attempt(allowing("file"), xslt, "<a/>");
        assertEquals(0, requests.get());
    }

    @Test
    public void packageNameUsedAsALocation() throws Exception {
        String uri = new File(dir, "package.xsl").toURI().toString();
        write("package.xsl", "<xsl:package name='" + uri + "' package-version='1.0'"
            + " version='3.0' xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
            + "<xsl:variable name='v' select=\"'CANARY'\" visibility='public'/>"
            + "</xsl:package>");
        String xslt = sheet("<xsl:use-package name='" + uri + "'/>", valueOf("$v"));

        GonzalezTransformerFactory factory = factory();
        factory.setPackageResolver(new PackageResolver());
        assertRefused(factory, xslt, "<a/>");

        factory = allowing("file");
        factory.setPackageResolver(new PackageResolver());
        assertEquals("CANARY", run(factory, xslt, "<a/>"));

        // a location the application has registered is its own choice
        factory = factory();
        PackageResolver resolver = new PackageResolver();
        resolver.registerPackageLocation(uri, uri);
        factory.setPackageResolver(resolver);
        assertEquals("CANARY", run(factory, xslt, "<a/>"));
    }

    // ---- the TemplatesHandler route ----

    @Test
    public void templatesHandlerUsesTheFactorySettings() throws Exception {
        String xslt = sheet("", valueOf("doc('" + xmlUri + "')"));
        try {
            String result = transform(templatesViaHandler(factory(), xslt), "<a/>");
            assertFalse(result, result.contains("CANARY"));
        } catch (Exception e) {
            assertRefusal(e);
        }
        assertEquals("CANARY",
            transform(templatesViaHandler(allowing("file"), xslt), "<a/>"));
    }

    // ---- writing ----

    @Test
    public void resultDocumentIsNotWrittenByDefault() throws Exception {
        File target = new File(dir, "written.txt");
        String xslt = sheet("", "<xsl:result-document href='" + target.toURI()
            + "' method='text'>CANARY</xsl:result-document>");
        attempt(factory(), xslt, "<a/>");
        assertFalse(target.exists());
        // permission to read is not permission to write
        attempt(allowing("all"), xslt, "<a/>");
        assertFalse(target.exists());

        GonzalezTransformerFactory factory = factory();
        factory.setAttribute(OUTPUT_ACCESS, "file");
        run(factory, xslt, "<a/>");
        assertTrue(target.exists());
    }

    // ---- the environment ----

    @Test
    public void environmentIsHiddenByDefault() throws Exception {
        String xslt = sheet("", valueOf("concat(count(available-environment-variables()),"
            + " '|', string-length(string(environment-variable('PATH'))))"));
        assertEquals("0|0", run(factory(), xslt, "<a/>"));
        assertFalse("0|0".equals(run(unrestricted(), xslt, "<a/>")));
    }

    @Test
    public void environmentIsHiddenFromStaticExpressions() throws Exception {
        String xslt = sheet("<xsl:variable name='v' static='yes'"
            + " select=\"count(available-environment-variables())\"/>", valueOf("$v"));
        assertEquals("0", run(factory(), xslt, "<a/>"));
        assertFalse("0".equals(run(unrestricted(), xslt, "<a/>")));
    }

    @Test
    public void unrestrictedProcessingAllowsEverything() throws Exception {
        File target = new File(dir, "written.txt");
        String xslt = sheet("", valueOf("doc('" + xmlUri + "')")
            + "<xsl:result-document href='" + target.toURI()
            + "' method='text'>x</xsl:result-document>");
        assertEquals("CANARY", run(unrestricted(), xslt, "<a/>"));
        assertTrue(target.exists());
    }

    // ---- helpers ----

    private void assertReadNeedsFileAccess(String body) throws Exception {
        String xslt = sheet("", body);
        assertRefused(factory(), xslt, "<a/>");
        assertEquals("CANARY", run(allowing("file"), xslt, "<a/>"));
    }

    private void assertAvailability(String expression) throws Exception {
        String xslt = sheet("", valueOf(expression));
        assertEquals("false", run(factory(), xslt, "<a/>"));
        assertEquals("true", run(allowing("file"), xslt, "<a/>"));
    }

    private static void assertRefused(GonzalezTransformerFactory factory,
            String xslt, String input) {
        try {
            String result = run(factory, xslt, input);
            fail("expected access to be refused, got: " + result);
        } catch (Exception e) {
            assertRefusal(e);
        }
    }

    private static void assertRefusal(Exception e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            String message = t.getMessage();
            if (message != null && message.toLowerCase().contains("access")
                    && message.contains("denied")) {
                return;
            }
        }
        throw new AssertionError("expected an access denial", e);
    }

    /** Runs a transformation that may or may not be refused. */
    private static String attempt(GonzalezTransformerFactory factory,
            String xslt, String input) {
        try {
            return run(factory, xslt, input);
        } catch (Exception e) {
            return "error";
        }
    }

    private static GonzalezTransformerFactory factory() {
        return new GonzalezTransformerFactory();
    }

    private static GonzalezTransformerFactory allowing(String protocols) {
        GonzalezTransformerFactory factory = factory();
        factory.setAttribute(STYLESHEET_ACCESS, protocols);
        return factory;
    }

    private static GonzalezTransformerFactory unrestricted() throws Exception {
        GonzalezTransformerFactory factory = factory();
        factory.setFeature(SECURE_PROCESSING, false);
        return factory;
    }

    private static String sheet(String top, String body) {
        return "<xsl:stylesheet version='3.0'"
            + " xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
            + "<xsl:output method='text'/>" + top
            + "<xsl:template match='/'>" + body + "</xsl:template>"
            + "</xsl:stylesheet>";
    }

    private static String valueOf(String expression) {
        return "<xsl:value-of select=\"" + expression + "\"/>";
    }

    private static String run(GonzalezTransformerFactory factory, String xslt,
            String input) throws Exception {
        StreamSource source = new StreamSource(
            new ByteArrayInputStream(xslt.getBytes("UTF-8")));
        return transform(factory.newTemplates(source), input);
    }

    private static Templates templatesViaHandler(GonzalezTransformerFactory factory,
            String xslt) throws Exception {
        TemplatesHandler handler = factory.newTemplatesHandler();
        Parser parser = new Parser();
        parser.setFeature("http://xml.org/sax/features/namespaces", true);
        SAXSource source = new SAXSource(parser,
            new InputSource(new ByteArrayInputStream(xslt.getBytes("UTF-8"))));
        parser.setContentHandler(handler);
        parser.parse(source.getInputSource());
        return handler.getTemplates();
    }

    private static String transform(Templates templates, String input)
            throws Exception {
        Transformer transformer = templates.newTransformer();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        transformer.transform(new StreamSource(
            new ByteArrayInputStream(input.getBytes("UTF-8"))),
            new StreamResult(out));
        return out.toString("UTF-8").trim();
    }

    private String write(String name, String content) throws IOException {
        File file = new File(dir, name);
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(content.getBytes("UTF-8"));
        }
        return file.toURI().toString();
    }

    private String url() {
        return "http://127.0.0.1:" + server.getLocalPort() + "/x";
    }

    private void serve() {
        while (!server.isClosed()) {
            try (Socket socket = server.accept()) {
                requests.incrementAndGet();
                InputStream in = socket.getInputStream();
                in.read(new byte[4096]);
                String response = redirectTo == null
                    ? "HTTP/1.0 200 OK\r\nContent-Type: text/xml\r\n\r\n<r/>"
                    : "HTTP/1.0 302 Found\r\nLocation: " + redirectTo + "\r\n\r\n";
                socket.getOutputStream().write(response.getBytes("US-ASCII"));
            } catch (IOException e) {
                return;
            }
        }
    }
}
