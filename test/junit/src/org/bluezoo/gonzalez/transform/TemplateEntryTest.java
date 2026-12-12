/*
 * TemplateEntryTest.java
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

import javax.xml.transform.Transformer;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Tests the current node and the current mode that a template finds on entry,
 * which are what its own xsl:next-match and xsl:apply-imports go by. A
 * template reached through a built-in rule that one of those invoked has the
 * node it matched as the current node, and one applied without a mode is in
 * the unnamed mode, whatever mode applied it.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
public class TemplateEntryTest {

    private static String transform(String body, String document) throws Exception {
        String stylesheet = "<xsl:stylesheet version='3.0' "
            + "xmlns:xsl='http://www.w3.org/1999/XSL/Transform'>"
            + "<xsl:output omit-xml-declaration='yes'/>" + body + "</xsl:stylesheet>";
        Transformer transformer = new GonzalezTransformerFactory().newTransformer(
            new StreamSource(bytes(stylesheet)));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        transformer.transform(new StreamSource(bytes(document)), new StreamResult(out));
        return out.toString("UTF-8");
    }

    private static ByteArrayInputStream bytes(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    /** As the W3C test next-match-003. */
    @Test
    public void nextMatchDownToTheElementRule() throws Exception {
        String body = "<xsl:template match='node()'><a><xsl:next-match/></a></xsl:template>"
            + "<xsl:template match='doc'><b><xsl:next-match/></b></xsl:template>"
            + "<xsl:template match='*[foo]'><c><xsl:next-match/></c></xsl:template>";
        assertEquals("<c><b><a><a/></a></b></c>", transform(body, "<doc><foo/></doc>"));
    }

    @Test
    public void applyImportsDownToTheElementRule() throws Exception {
        String body = "<xsl:template match='doc'><out><xsl:apply-imports/></out></xsl:template>"
            + "<xsl:template match='item'><i><xsl:value-of select='name(current())'/>"
            + "<xsl:next-match/></i></xsl:template>";
        assertEquals("<out><i>itema</i><i>itemb</i></out>",
            transform(body, "<doc><item>a</item><item>b</item></doc>"));
    }

    @Test
    public void nextMatchToShallowCopy() throws Exception {
        String body = "<xsl:mode on-no-match='shallow-copy'/>"
            + "<xsl:template match='*'><xsl:next-match/></xsl:template>";
        String document = "<doc><a x=\"1\">t</a><b/></doc>";
        assertEquals(document, transform(body, document));
    }

    @Test
    public void applyImportsToShallowCopy() throws Exception {
        String body = "<xsl:mode on-no-match='shallow-copy'/>"
            + "<xsl:template match='*'><xsl:apply-imports/></xsl:template>";
        String document = "<doc><a x=\"1\">t</a><b/></doc>";
        assertEquals(document, transform(body, document));
    }

    /** Attributes, and elements, reached by shallow-skip. */
    @Test
    public void nextMatchToShallowSkip() throws Exception {
        String body = "<xsl:mode on-no-match='shallow-skip'/>"
            + "<xsl:template match='*'><e n='{name(current())}'><xsl:next-match/></e></xsl:template>"
            + "<xsl:template match='@*'>[<xsl:value-of select='name(current())'/>"
            + "<xsl:next-match/>]</xsl:template>";
        assertEquals("<e n=\"doc\"><e n=\"a\">[x]</e></e>",
            transform(body, "<doc><a x='1'/></doc>"));
    }

    @Test
    public void applyImportsToShallowSkip() throws Exception {
        String body = "<xsl:mode on-no-match='shallow-skip'/>"
            + "<xsl:template match='doc'><xsl:apply-imports/></xsl:template>"
            + "<xsl:template match='a|@x'>[<xsl:value-of select='name(current())'/>"
            + "<xsl:next-match/>]</xsl:template>";
        assertEquals("[a[x]]", transform(body, "<doc><a x='1'/></doc>"));
    }

    /** Parameters still pass through the built-in rule. */
    @Test
    public void parametersPassThrough() throws Exception {
        String body = "<xsl:template match='doc'><out><xsl:next-match>"
            + "<xsl:with-param name='p' select=\"'v'\"/></xsl:next-match></out></xsl:template>"
            + "<xsl:template match='a'><xsl:param name='p'/>"
            + "<xsl:value-of select='concat(name(current()), $p)'/></xsl:template>";
        assertEquals("<out>av</out>", transform(body, "<doc><a/></doc>"));
    }

    // ===== The current mode after apply-templates without a mode =====

    /** Templates that are in mode m, and then ask for no mode. */
    private static final String FROM_MODE_M =
        "<xsl:template match='/'><out><xsl:apply-templates select='doc' mode='m'/></out></xsl:template>"
        + "<xsl:template match='doc' mode='m'><xsl:apply-templates select='*'/></xsl:template>";

    @Test
    public void currentModeIsThatOfTheTemplate() throws Exception {
        String body = FROM_MODE_M
            + "<xsl:template match='a'><xsl:apply-templates select='b' mode='#current'/></xsl:template>"
            + "<xsl:template match='b'>unnamed</xsl:template>"
            + "<xsl:template match='b' mode='m'>m</xsl:template>";
        assertEquals("<out>unnamed</out>", transform(body, "<doc><a><b/></a></doc>"));
    }

    @Test
    public void nextMatchStaysInTheModeOfTheTemplate() throws Exception {
        String body = FROM_MODE_M
            + "<xsl:template match='a'><xsl:next-match/></xsl:template>"
            + "<xsl:template match='*'>unnamed</xsl:template>"
            + "<xsl:template match='*' mode='m' priority='-2'>m</xsl:template>";
        assertEquals("<out>unnamed</out>", transform(body, "<doc><a/></doc>"));
    }

    @Test
    public void builtInRulesStayInTheModeAskedFor() throws Exception {
        String body = FROM_MODE_M
            + "<xsl:template match='b'>unnamed</xsl:template>"
            + "<xsl:template match='b' mode='m'>m</xsl:template>";
        assertEquals("<out>unnamed</out>", transform(body, "<doc><a><b/></a></doc>"));
    }

    @Test
    public void currentModeForAnAtomicValue() throws Exception {
        String body = "<xsl:template match='/'><out><xsl:apply-templates select='doc' mode='m'/>"
            + "</out></xsl:template>"
            + "<xsl:template match='doc' mode='m'><xsl:apply-templates select=\"'x'\"/></xsl:template>"
            + "<xsl:template match='.[. instance of xs:string]' "
            + "xmlns:xs='http://www.w3.org/2001/XMLSchema'>"
            + "<xsl:apply-templates select='1' mode='#current'/></xsl:template>"
            + "<xsl:template match='.[. instance of xs:integer]' "
            + "xmlns:xs='http://www.w3.org/2001/XMLSchema'>unnamed</xsl:template>"
            + "<xsl:template match='.[. instance of xs:integer]' mode='m' "
            + "xmlns:xs='http://www.w3.org/2001/XMLSchema'>m</xsl:template>";
        assertEquals("<out>unnamed</out>", transform(body, "<doc/>"));
    }
}
