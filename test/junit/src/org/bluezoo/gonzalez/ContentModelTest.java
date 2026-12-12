/*
 * ContentModelTest.java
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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Pattern;

import org.junit.Test;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests validation of element content against DTD content models.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class ContentModelTest {

    private static final String LIMIT =
        "http://www.nongnu.org/gonzalez/properties/max-content-model-ambiguity";

    private static final int TIMEOUT = 5000;

    // ===== What matches =====

    /**
     * A content model is a regular expression over element names, so the
     * answers of java.util.regex are a reference for those of the parser.
     * Every string of up to six children is tried against each of many
     * models, including ones that XML would call non-deterministic.
     */
    @Test
    public void agreesWithRegularExpressions() throws Exception {
        compare(new Random(20261212L), 400, 3, 3, 6);
    }

    /** The same for models that use each name often. */
    @Test
    public void agreesWithRegularExpressionsForLargeModels() throws Exception {
        compare(new Random(20261213L), 60, 3, 14, 5);
    }

    private static void compare(Random random, int models, int depth, int width, int length)
            throws Exception {
        List<String> contents = new ArrayList<String>();
        contents.add("");
        for (int i = 0; i < contents.size(); i++) {
            String content = contents.get(i);
            if (content.length() < length) {
                contents.add(content + 'a');
                contents.add(content + 'b');
                contents.add(content + 'c');
            }
        }
        for (int i = 0; i < models; i++) {
            StringBuilder model = new StringBuilder();
            StringBuilder regex = new StringBuilder();
            group(random, depth, width, model, regex);
            Pattern pattern = Pattern.compile(regex.toString());
            for (String content : contents) {
                boolean expected = pattern.matcher(content).matches();
                // With no limit, however ambiguous the model
                List<String> errors = limited(model.toString(), content, Integer.valueOf(0)).errors;
                // A choice that repeats a name is an error of its own
                for (int e = errors.size() - 1; e >= 0; e--) {
                    if (errors.get(e).contains("No Duplicate Types")) {
                        errors.remove(e);
                    }
                }
                if (errors.isEmpty() != expected) {
                    fail("model " + model + " content '" + content + "' should "
                        + (expected ? "" : "not ") + "be valid: " + errors);
                }
            }
        }
    }

    /** A repeated group has to be complete each time round. */
    @Test
    public void incompleteRepetitionsAreInvalid() throws Exception {
        assertInvalid("(a,b)*", "aba");
        assertInvalid("(a,b)+", "aba");
        assertInvalid("((a,b)*,c)", "abac");
        assertInvalid("(a,b,c)*", "abcab");
    }

    /** Matching does not commit to a choice before it has to. */
    @Test
    public void modelsThatNeedToKeepChoicesOpen() throws Exception {
        assertValid("(a?,a)", "a");
        assertValid("(a*,a)", "aaa");
        assertValid("((a,b)|(a,c))", "ac");
        assertValid("(a?|b?)", "");
    }

    @Test
    public void oneErrorForEachElementThatDoesNotMatch() throws Exception {
        List<String> errors = validate("(a,b)", "ccc");
        assertEquals(errors.toString(), 1, errors.size());
        assertTrue(errors.get(0), errors.get(0).startsWith(
            "Content of element 'r' does not match content model."));
        assertTrue(errors.get(0), errors.get(0).contains("'c'"));

        errors = validate("(a,b)", "a");
        assertEquals(errors.toString(), 1, errors.size());
        assertTrue(errors.get(0), errors.get(0).contains("ends too soon"));
    }

    // ===== The limit on ambiguity =====

    /** A model that leaves as many places possible as it has names. */
    private static String ambiguous(int names) {
        return "(" + repeat("a?,", names - 1) + "a?)";
    }

    private static Recorder limited(String model, String content, Object limit) throws Exception {
        Recorder recorder = new Recorder();
        Parser parser = parser(recorder);
        if (limit != null) {
            parser.setProperty(LIMIT, limit);
        }
        parser.parse(input(model, content));
        return recorder;
    }

    private static void assertLimit(String model, String content, Object limit) throws Exception {
        try {
            limited(model, content, limit);
            fail("expected the limit");
        } catch (SAXException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Content model ambiguity limit"));
        }
    }

    @Test
    public void ambiguityIsLimitedByDefault() throws Exception {
        assertEquals(0, limited(ambiguous(64), "aa", null).errors.size());
        assertLimit(ambiguous(66), "aa", null);
    }

    @Test
    public void ambiguityLimitCanBeSet() throws Exception {
        assertEquals(Integer.valueOf(64), parser(new Recorder()).getProperty(LIMIT));
        assertLimit(ambiguous(12), "aa", Integer.valueOf(10));
        assertEquals(0, limited(ambiguous(200), "aa", Integer.valueOf(0)).errors.size());
    }

    // ===== Time =====

    @Test(timeout = TIMEOUT)
    public void choiceOfGroupsThatStartOptionally() throws Exception {
        StringBuilder model = new StringBuilder("((z?,e0)");
        for (int i = 1; i < 30000; i++) {
            model.append("|(z?,e").append(i).append(')');
        }
        assertDocumentValid(model.append(")*").toString(), repeat("<e29999/>", 30000), "e29999");
    }

    @Test(timeout = TIMEOUT)
    public void longSequenceOfOptionalNamesInOrder() throws Exception {
        StringBuilder model = new StringBuilder("(e0?");
        StringBuilder content = new StringBuilder("<e0/>");
        for (int i = 1; i < 60000; i++) {
            model.append(",e").append(i).append('?');
            content.append("<e").append(i).append("/>");
        }
        model.append(")*");
        assertDocumentValid(model.toString(), content.toString(), "e0");
    }

    @Test(timeout = TIMEOUT)
    public void longSequenceWithOneNameThroughout() throws Exception {
        assertDocumentValid("(" + repeat("a,", 59999) + "a)", repeat("<a/>", 60000), "a");
    }

    @Test(timeout = TIMEOUT)
    public void ambiguityWithinTheLimitAndManyChildren() throws Exception {
        assertDocumentValid("(" + repeat("a?,", 49) + "a?)*", repeat("<a/>", 100000), "a");
    }

    // ===== Helpers =====

    /** Writes a random group over a, b and c, and the same as a regex. */
    private static void group(Random random, int depth, int width, StringBuilder model,
            StringBuilder regex) {
        boolean sequence = random.nextBoolean();
        int size = 1 + random.nextInt(width);
        model.append('(');
        regex.append("(?:");
        for (int i = 0; i < size; i++) {
            if (i > 0) {
                model.append(sequence ? ',' : '|');
                if (!sequence) {
                    regex.append('|');
                }
            }
            if (depth > 1 && random.nextInt(3) == 0) {
                group(random, depth - 1, width, model, regex);
            } else {
                char name = (char) ('a' + random.nextInt(3));
                model.append(name);
                regex.append(name);
                occurrence(random, model, regex);
            }
        }
        model.append(')');
        regex.append(')');
        occurrence(random, model, regex);
    }

    private static void occurrence(Random random, StringBuilder model, StringBuilder regex) {
        int kind = random.nextInt(6);
        if (kind < 3) {
            char indicator = "?*+".charAt(kind);
            model.append(indicator);
            regex.append(indicator);
        }
    }

    private static final class Recorder extends DefaultHandler {
        final List<String> errors = new ArrayList<String>();

        @Override
        public void error(SAXParseException e) {
            errors.add(e.getMessage());
        }
    }

    private static Parser parser(Recorder recorder) throws Exception {
        Parser parser = new Parser();
        parser.setContentHandler(recorder);
        parser.setErrorHandler(recorder);
        parser.setFeature("http://xml.org/sax/features/validation", true);
        return parser;
    }

    /** A document whose root has the model and the named one-letter children. */
    private static InputSource input(String model, String content) {
        StringBuilder sb = new StringBuilder("<!DOCTYPE r [<!ELEMENT r ").append(model)
            .append("><!ELEMENT a EMPTY><!ELEMENT b EMPTY><!ELEMENT c EMPTY>]><r>");
        for (int i = 0; i < content.length(); i++) {
            sb.append('<').append(content.charAt(i)).append("/>");
        }
        return source(sb.append("</r>").toString());
    }

    private static InputSource source(String document) {
        return new InputSource(new ByteArrayInputStream(document.getBytes(StandardCharsets.UTF_8)));
    }

    private static List<String> validate(String model, String content) throws Exception {
        Recorder recorder = new Recorder();
        parser(recorder).parse(input(model, content));
        return recorder.errors;
    }

    private static void assertValid(String model, String content) throws Exception {
        assertEquals(model + " with " + content, "[]", validate(model, content).toString());
    }

    private static void assertInvalid(String model, String content) throws Exception {
        assertTrue(model + " accepted " + content, !validate(model, content).isEmpty());
    }

    /** Checks a document whose children are all of one declared name, or undeclared. */
    private static void assertDocumentValid(String model, String content, String declared)
            throws Exception {
        Recorder recorder = new Recorder();
        Parser parser = parser(recorder);
        parser.parse(source("<!DOCTYPE r [<!ELEMENT r " + model + "><!ELEMENT " + declared
            + " EMPTY>]><r>" + content + "</r>"));
        for (String error : recorder.errors) {
            assertTrue(error, error.contains("is not declared"));
        }
    }

    private static String repeat(String unit, int count) {
        StringBuilder sb = new StringBuilder(unit.length() * count);
        for (int i = 0; i < count; i++) {
            sb.append(unit);
        }
        return sb.toString();
    }
}
