/*
 * DtdComplexityTest.java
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
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.ext.DefaultHandler2;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests that the work a DTD can ask for is in proportion to the size of the
 * document. Each timed case took many times its limit when the work grew with
 * the square of the size, and takes a small fraction of it when it does not.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class DtdComplexityTest {

    private static final int TIMEOUT = 5000;

    // ===== Declarations that arrive in pieces =====

    @Test(timeout = TIMEOUT)
    public void longEntityValueInPieces() throws Exception {
        pieces("<!DOCTYPE r [<!ENTITY e '" + repeat("x", 200000) + "'>]><r/>");
    }

    @Test(timeout = TIMEOUT)
    public void longEnumerationInPieces() throws Exception {
        pieces("<!DOCTYPE r [<!ATTLIST r a (x" + repeat("|x", 100000) + ") #IMPLIED>]><r/>");
    }

    @Test(timeout = TIMEOUT)
    public void longContentModelInPieces() throws Exception {
        pieces("<!DOCTYPE r [<!ELEMENT r (x" + repeat("|x", 150000) + ")*>]><r/>");
    }

    @Test(timeout = TIMEOUT)
    public void longSystemLiteralInPieces() throws Exception {
        pieces("<!DOCTYPE r [<!ENTITY e SYSTEM '" + repeat("x", 400000) + "'>]><r/>");
    }

    @Test(timeout = TIMEOUT)
    public void longSystemIdentifierOfTheDoctypeInPieces() throws Exception {
        Recorder recorder = new Recorder();
        Parser parser = parser(recorder, false);
        parser.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        feed(parser, "<!DOCTYPE r SYSTEM '" + repeat("x", 400000) + "'><r/>", 1);
    }

    /** A reference in the subset is a name, and limited like any other. */
    @Test
    public void unterminatedParameterEntityReferenceIsRejectedWhileArriving() throws Exception {
        Parser parser = parser(new Recorder(), false);
        ByteBuffer buffer = ByteBuffer.allocate(65536);
        buffer.put(("<!DOCTYPE r [%" + repeat("p", 5000)).getBytes(StandardCharsets.UTF_8));
        buffer.flip();
        try {
            parser.receive(buffer);
            fail("expected the name length limit");
        } catch (SAXException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Name length limit"));
        }
    }

    /** A declaration divided at any point reports what a whole one does. */
    @Test
    public void declarationsDividedAnywhere() throws Exception {
        String document = "<!DOCTYPE r [\n"
            + "<!ELEMENT r (a|b)*>\n"
            + "<!ENTITY gt2 'a>b\"c>'>\n"
            + "<!ENTITY ext SYSTEM \"x'>y\">\n"
            + "<!NOTATION n SYSTEM 'n>m'>\n"
            + "<!ATTLIST r one CDATA \">'>\" two (p|q) 'q' >\n"
            + "<!-- a > comment -->\n"
            + "<?pi with > ?>\n"
            + "<!ELEMENT a EMPTY><!ELEMENT b EMPTY>\n"
            + "]><r>&gt2;<a/></r>";
        List<String> whole = events(document, 0);
        assertTrue(whole.toString(), whole.contains("attribute two=q"));
        assertTrue(whole.toString(), whole.contains("attribute one=>'>"));
        for (int chunk = 1; chunk <= 40; chunk++) {
            assertEquals("pieces of " + chunk, whole, events(document, chunk));
        }
    }

    /** A declaration is parsed once, however many pieces it arrives in. */
    @Test
    public void declarationsDividedAnywhereAreReportedOnce() throws Exception {
        String document = "<!DOCTYPE r [<!ELEMENT r EMPTY>"
            + "<!ATTLIST r a (x|x) #IMPLIED b CDATA 'v' c ID #IMPLIED>]><r/>";
        for (int chunk = 1; chunk <= 40; chunk++) {
            Recorder recorder = new Recorder();
            Parser parser = parser(recorder, true);
            parser.setProperty("http://xml.org/sax/properties/declaration-handler", recorder);
            feed(parser, document, chunk);
            assertEquals("pieces of " + chunk, 1, recorder.count("No Duplicate Types"));
            assertEquals("pieces of " + chunk, "[attributeDecl a, attributeDecl b, attributeDecl c]",
                recorder.declarations.toString());
        }
    }

    @Test
    public void malformedDeclarationsInPiecesAreStillFatal() throws Exception {
        String[] documents = {
            "<!DOCTYPE r [<!ELEMENT r (a, 'b)>]><r/>",
            "<!DOCTYPE r [<!ENTITY e 'x' junk>]><r/>",
            "<!DOCTYPE r [<!ATTLIST r a (x y) #IMPLIED>]><r/>",
            "<!DOCTYPE r [<!ENTITY e 'never closed>]><r/>",
        };
        for (String document : documents) {
            for (int chunk : new int[] { 1, 7 }) {
                try {
                    events(document, chunk);
                    fail("accepted: " + document);
                } catch (SAXException e) {
                    // expected
                }
            }
        }
    }

    // ===== Declared attributes and the elements that have them =====

    @Test(timeout = TIMEOUT)
    public void manyOptionalAttributesAndManyElements() throws Exception {
        parse(attlist(80000, "CDATA #IMPLIED") + "<r>" + repeat("<e/>", 80000) + "</r>", false);
    }

    @Test(timeout = TIMEOUT)
    public void manyRequiredAttributesAllMissing() throws Exception {
        parse(attlist(40000, "CDATA #REQUIRED") + "<r>" + repeat("<e/>", 4000) + "</r>", true);
    }

    @Test
    public void missingRequiredAttributesAreSummarised() throws Exception {
        Recorder few = parse(attlist(10, "CDATA #REQUIRED") + "<r><e/></r>", true);
        assertEquals(10, few.count("Required Attribute"));
        assertEquals(0, few.count("more required"));

        Recorder many = parse(attlist(25, "CDATA #REQUIRED") + "<r><e a3='' a20=''/></r>", true);
        assertEquals(11, many.count("Required Attribute"));
        assertEquals(1, many.count("13 more required attributes"));
    }

    @Test(timeout = TIMEOUT)
    public void manyIdAttributesDeclared() throws Exception {
        StringBuilder sb = new StringBuilder("<!DOCTYPE r [<!ATTLIST r");
        for (int i = 0; i < 40000; i++) {
            sb.append(" c").append(i).append(" CDATA #IMPLIED");
        }
        for (int i = 0; i < 40000; i++) {
            sb.append(" d").append(i).append(" ID #IMPLIED");
        }
        Recorder recorder = parse(sb.append(">]><r/>").toString(), true);
        assertEquals(39999, recorder.count("One ID per Element Type"));
    }

    @Test(timeout = TIMEOUT)
    public void manyUsesOfALongEnumeration() throws Exception {
        StringBuilder sb = new StringBuilder("<!DOCTYPE r [<!ATTLIST e a (v0");
        for (int i = 1; i < 60000; i++) {
            sb.append("|v").append(i);
        }
        sb.append(") #IMPLIED>]><r>").append(repeat("<e a='v59999'/>", 60000)).append("</r>");
        parse(sb.toString(), true);
    }

    @Test
    public void valueOutsideAnEnumerationIsReported() throws Exception {
        Recorder recorder = parse(
            "<!DOCTYPE r [<!ELEMENT r EMPTY><!ATTLIST r a (x|y) #IMPLIED>]><r a='z'/>", true);
        assertEquals(1, recorder.count("Enumeration"));
    }

    // ===== Large declarations =====

    @Test(timeout = TIMEOUT)
    public void largeEnumerationValidating() throws Exception {
        parse("<!DOCTYPE r [<!ATTLIST r a (" + names(150000, "|") + ") #IMPLIED>]><r/>", true);
    }

    @Test(timeout = TIMEOUT)
    public void largeChoiceDeclaration() throws Exception {
        parse("<!DOCTYPE r [<!ELEMENT r (" + names(150000, "|") + ")*>]><r/>", false);
    }

    @Test(timeout = TIMEOUT)
    public void largeMixedDeclarationValidating() throws Exception {
        parse("<!DOCTYPE r [<!ELEMENT r (#PCDATA|" + names(150000, "|") + ")*>]><r/>", true);
    }

    @Test
    public void duplicateNamesAreStillReported() throws Exception {
        assertEquals(2, parse("<!DOCTYPE r [<!ELEMENT r (a|b|a|a)*>]><r/>", true)
            .count("No Duplicate Types"));
        assertEquals(1, parse("<!DOCTYPE r [<!ELEMENT r (#PCDATA|a|a)*>]><r/>", true)
            .count("No Duplicate Types"));
        assertEquals(1, parse("<!DOCTYPE r [<!ELEMENT r ANY><!ATTLIST r a (x|y|x) #IMPLIED>]><r/>",
            true).count("No Duplicate Types"));
    }

    // ===== Validating against a large choice =====

    private static String choice(String prefix, int alternatives, String child, int children) {
        return "<!DOCTYPE r [<!ELEMENT r (" + prefix + names(alternatives, "|") + ")*>"
            + "<!ELEMENT " + child + " EMPTY>]><r>" + repeat("<" + child + "/>", children) + "</r>";
    }

    @Test(timeout = TIMEOUT)
    public void manyChildrenOfALargeChoice() throws Exception {
        Recorder recorder = parse(choice("", 40000, "n39999", 40000), true);
        assertEquals(0, recorder.errors.size());
    }

    @Test(timeout = TIMEOUT)
    public void manyChildrenOfALargeMixedModel() throws Exception {
        Recorder recorder = parse(choice("#PCDATA|", 60000, "n59999", 60000), true);
        assertEquals(0, recorder.errors.size());
    }

    @Test(timeout = TIMEOUT)
    public void manyChildrenNotAllowedByALargeMixedModel() throws Exception {
        Recorder recorder = parse(choice("#PCDATA|", 20000, "other", 20000), true);
        assertEquals(20000, recorder.count("not allowed in content"));
    }

    /** Choices whose alternatives are groups match as they did. */
    @Test
    public void choiceOfGroups() throws Exception {
        String dtd = "<!DOCTYPE r [<!ELEMENT r ((a,b)|c+|(d?,e))*><!ELEMENT a EMPTY>"
            + "<!ELEMENT b EMPTY><!ELEMENT c EMPTY><!ELEMENT d EMPTY><!ELEMENT e EMPTY>]>";
        String[] valid = { "", "<a/><b/>", "<c/><c/><a/><b/><e/><d/><e/>" };
        String[] invalid = { "<a/>", "<b/>", "<d/><c/>", "<a/><c/>" };
        for (String content : valid) {
            assertEquals(content, 0, parse(dtd + "<r>" + content + "</r>", true).errors.size());
        }
        for (String content : invalid) {
            assertTrue(content, parse(dtd + "<r>" + content + "</r>", true).errors.size() > 0);
        }
    }

    // ===== Helpers =====

    private static final class Recorder extends DefaultHandler2 {
        final List<String> events = new ArrayList<String>();
        final List<String> errors = new ArrayList<String>();
        final List<String> declarations = new ArrayList<String>();
        private final StringBuilder text = new StringBuilder();

        int count(String part) {
            int n = 0;
            for (String error : errors) {
                if (error.contains(part)) {
                    n++;
                }
            }
            return n;
        }

        private void flush() {
            if (text.length() > 0) {
                events.add("text " + text);
                text.setLength(0);
            }
        }

        @Override
        public void error(SAXParseException e) {
            errors.add(e.getMessage());
        }

        @Override
        public void startElement(String uri, String local, String name, Attributes attributes) {
            flush();
            events.add("start " + name);
            for (int i = 0; i < attributes.getLength(); i++) {
                events.add("attribute " + attributes.getQName(i) + "=" + attributes.getValue(i));
            }
        }

        @Override
        public void endElement(String uri, String local, String name) {
            flush();
            events.add("end " + name);
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            text.append(ch, start, length);
        }

        @Override
        public void processingInstruction(String target, String data) {
            events.add("pi " + target + " " + data);
        }

        @Override
        public void attributeDecl(String element, String name, String type, String mode,
                String value) {
            declarations.add("attributeDecl " + name);
        }

        @Override
        public void notationDecl(String name, String publicId, String systemId) {
            events.add("notation " + name);
        }
    }

    private static Parser parser(Recorder recorder, boolean validate) throws Exception {
        Parser parser = new Parser();
        parser.setContentHandler(recorder);
        parser.setErrorHandler(recorder);
        parser.setDTDHandler(recorder);
        if (validate) {
            parser.setFeature("http://xml.org/sax/features/validation", true);
        }
        return parser;
    }

    private static Recorder parse(String document, boolean validate) throws Exception {
        Recorder recorder = new Recorder();
        parser(recorder, validate).parse(new InputSource(
            new ByteArrayInputStream(document.getBytes(StandardCharsets.UTF_8))));
        return recorder;
    }

    private static void feed(Parser parser, String document, int chunk) throws Exception {
        byte[] bytes = document.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = ByteBuffer.allocate(chunk + 65536);
        for (int offset = 0; offset < bytes.length; offset += chunk) {
            buffer.put(bytes, offset, Math.min(chunk, bytes.length - offset));
            buffer.flip();
            parser.receive(buffer);
            buffer.compact();
        }
        parser.close();
    }

    /** Parses a document given to the parser a byte at a time. */
    private static void pieces(String document) throws Exception {
        feed(parser(new Recorder(), false), document, 1);
    }

    /** The events of a document, whole if {@code chunk} is zero. */
    private static List<String> events(String document, int chunk) throws Exception {
        if (chunk == 0) {
            return parse(document, false).events;
        }
        Recorder recorder = new Recorder();
        feed(parser(recorder, false), document, chunk);
        return recorder.events;
    }

    private static String attlist(int count, String declaration) {
        StringBuilder sb = new StringBuilder("<!DOCTYPE r [<!ATTLIST e");
        for (int i = 0; i < count; i++) {
            sb.append(" a").append(i).append(' ').append(declaration);
        }
        return sb.append(">]>").toString();
    }

    private static String names(int count, String separator) {
        StringBuilder sb = new StringBuilder(count * 8);
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                sb.append(separator);
            }
            sb.append('n').append(i);
        }
        return sb.toString();
    }

    private static String repeat(String unit, int count) {
        StringBuilder sb = new StringBuilder(unit.length() * count);
        for (int i = 0; i < count; i++) {
            sb.append(unit);
        }
        return sb.toString();
    }
}
