/*
 * XMLWriterInvalidInputTest.java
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
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import org.junit.Test;
import org.xml.sax.helpers.DefaultHandler;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * Tests that XMLWriter refuses what would make the document ill-formed:
 * characters that XML does not allow, and names that are not names.
 *
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
// The whole-value write methods are deprecated but still supported, so they are covered too.
@SuppressWarnings("deprecation")
public class XMLWriterInvalidInputTest {

    /** Characters that may not appear in an XML 1.0 document at all. */
    private static final String[] NOT_CHARACTERS = {
        "\u0000", "\u0001", "\u000B", "\u001F", "\uFFFE", "\uFFFF",
        "\uD800", "\uDC00"
    };

    private static final String[] NOT_NAMES = {
        "", "a b", "a=\"1\"", "x><y", "1a", "-a", ".a", "a/", "a&", "a\u0000",
        "a\uD800", "\uDC00a"
    };

    /** Something written inside the start tag or content of an element. */
    private interface Job {
        void write(XMLWriter writer, String value) throws IOException;
    }

    private static final Job TEXT = new Job() {
        @Override
        public void write(XMLWriter writer, String value) throws IOException {
            writer.writeCharacters("a" + value + "b");
        }
    };

    private static final Job CHAR_ARRAY = new Job() {
        @Override
        public void write(XMLWriter writer, String value) throws IOException {
            char[] chars = ("a" + value + "b").toCharArray();
            writer.writeCharacters(chars, 0, chars.length);
        }
    };

    private static final Job ATTRIBUTE = new Job() {
        @Override
        public void write(XMLWriter writer, String value) throws IOException {
            writer.writeAttribute("x", "a" + value + "b");
        }
    };

    private static final Job NAMESPACE_URI = new Job() {
        @Override
        public void write(XMLWriter writer, String value) throws IOException {
            writer.writeNamespace("p", "urn:a" + value + "b");
        }
    };

    private static final Job COMMENT = new Job() {
        @Override
        public void write(XMLWriter writer, String value) throws IOException {
            writer.writeComment("a" + value + "b");
        }
    };

    private static final Job INSTRUCTION = new Job() {
        @Override
        public void write(XMLWriter writer, String value) throws IOException {
            writer.writeProcessingInstruction("t", "a" + value + "b");
        }
    };

    private static final Job CDATA = new Job() {
        @Override
        public void write(XMLWriter writer, String value) throws IOException {
            writer.writeStartCDATA();
            writer.writeCharacters("a" + value + "b");
            writer.writeEndCDATA();
        }
    };

    private static final Job[] CONTENT = {
        TEXT, CHAR_ARRAY, ATTRIBUTE, NAMESPACE_URI, COMMENT, INSTRUCTION, CDATA
    };

    private static byte[] write(Charset charset, boolean xml11, Job job, String value)
            throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        XMLWriter writer = new XMLWriter(out);
        writer.setCharset(charset);
        writer.setXml11(xml11);
        writer.writeStartElement("r");
        job.write(writer, value);
        writer.writeEndElement();
        writer.close();
        return out.toByteArray();
    }

    private static void assertRefused(Charset charset, boolean xml11, Job job, String value) {
        try {
            byte[] written = write(charset, xml11, job, value);
            fail("Written as " + new String(written, charset));
        } catch (IOException e) {
            // expected
        }
    }

    private static void assertParses(byte[] document) throws Exception {
        GonzalezSAXParserFactory factory = new GonzalezSAXParserFactory();
        factory.setNamespaceAware(true);
        factory.newSAXParser().parse(new ByteArrayInputStream(document), new DefaultHandler());
    }

    // ===== Characters =====

    @Test
    public void charactersOutsideXmlAreRefused() {
        Charset[] charsets = { StandardCharsets.UTF_8, StandardCharsets.US_ASCII };
        for (int c = 0; c < charsets.length; c++) {
            for (int j = 0; j < CONTENT.length; j++) {
                for (int v = 0; v < NOT_CHARACTERS.length; v++) {
                    assertRefused(charsets[c], false, CONTENT[j], NOT_CHARACTERS[v]);
                }
            }
        }
    }

    @Test
    public void theRestAreWritten() throws Exception {
        // White space, U+FFFD, and a character beyond the sixteen bit range
        String value = "\t\n\r \u00E9\uFFFD\uD83D\uDE00";
        for (int j = 0; j < CONTENT.length; j++) {
            assertParses(write(StandardCharsets.UTF_8, false, CONTENT[j], value));
        }
    }

    /** XML 1.1 allows most controls, as references only. */
    @Test
    public void controlsInXml11() throws Exception {
        Job[] escaped = { TEXT, CHAR_ARRAY, ATTRIBUTE, NAMESPACE_URI };
        for (int j = 0; j < escaped.length; j++) {
            write(StandardCharsets.UTF_8, true, escaped[j], "\u0001\u001F\u0086");
        }
        Job[] literal = { COMMENT, INSTRUCTION, CDATA };
        for (int j = 0; j < literal.length; j++) {
            assertRefused(StandardCharsets.UTF_8, true, literal[j], "\u0001");
            assertRefused(StandardCharsets.UTF_8, true, literal[j], "\u0086");
        }
        for (int j = 0; j < CONTENT.length; j++) {
            assertRefused(StandardCharsets.UTF_8, true, CONTENT[j], "\u0000");
            assertRefused(StandardCharsets.UTF_8, true, CONTENT[j], "\uFFFF");
        }
    }

    // ===== Names =====

    private static final Job[] NAMED = {
        new Job() {
            @Override
            public void write(XMLWriter writer, String name) throws IOException {
                writer.writeStartElement(name);
                writer.writeEndElement();
            }
        },
        new Job() {
            @Override
            public void write(XMLWriter writer, String name) throws IOException {
                writer.writeStartElement("", name);
                writer.writeEndElement();
            }
        },
        new Job() {
            @Override
            public void write(XMLWriter writer, String name) throws IOException {
                writer.writeStartElement("p", name, "urn:p");
                writer.writeEndElement();
            }
        },
        new Job() {
            @Override
            public void write(XMLWriter writer, String name) throws IOException {
                writer.writeAttribute(name, "v");
            }
        },
        new Job() {
            @Override
            public void write(XMLWriter writer, String name) throws IOException {
                writer.writeAttribute("p", name, "urn:p", "v");
            }
        },
        new Job() {
            @Override
            public void write(XMLWriter writer, String name) throws IOException {
                writer.writeStartAttribute(name);
                writer.writeEndAttribute();
            }
        },
        new Job() {
            @Override
            public void write(XMLWriter writer, String name) throws IOException {
                writer.writeProcessingInstruction(name);
            }
        },
        new Job() {
            @Override
            public void write(XMLWriter writer, String name) throws IOException {
                writer.writeEntityRef(name);
            }
        }
    };

    @Test
    public void invalidNamesAreRefused() {
        for (int j = 0; j < NAMED.length; j++) {
            for (int n = 0; n < NOT_NAMES.length; n++) {
                assertRefused(StandardCharsets.UTF_8, false, NAMED[j], NOT_NAMES[n]);
            }
        }
    }

    @Test
    public void invalidPrefixIsRefused() {
        Job prefix = new Job() {
            @Override
            public void write(XMLWriter writer, String name) throws IOException {
                writer.writeNamespace(name, "urn:p");
            }
        };
        // An empty prefix is the default namespace
        for (int n = 1; n < NOT_NAMES.length; n++) {
            assertRefused(StandardCharsets.UTF_8, false, prefix, NOT_NAMES[n]);
        }
        assertRefused(StandardCharsets.UTF_8, false, prefix, "a:b");
    }

    /** A refused name leaves nothing behind, and the writer as it was. */
    @Test
    public void writerCarriesOnAfterARefusedName() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        XMLWriter writer = new XMLWriter(out);
        writer.writeStartElement("r");
        try {
            writer.writeStartElement("a b");
            fail();
        } catch (IOException e) {
            // expected
        }
        try {
            writer.writeAttribute("x y", "1");
            fail();
        } catch (IOException e) {
            // expected
        }
        writer.writeAttribute("x", "1");
        writer.writeEndElement();
        writer.close();
        assertEquals("<r x=\"1\"/>", new String(out.toByteArray(), StandardCharsets.UTF_8));
    }

    @Test
    public void unusualNamesAreWritten() throws Exception {
        String[] names = { "a.b-c_1", "_", "\u00E9l\u00E8ve", "x\u00B7", "\uD840\uDC00y" };
        for (int j = 0; j < 2; j++) {
            for (int n = 0; n < names.length; n++) {
                assertParses(write(StandardCharsets.UTF_8, false, NAMED[j], names[n]));
            }
        }
    }

    /** The XML declaration is written as a processing instruction, first. */
    @Test
    public void xmlIsNotATargetAfterTheStart() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        XMLWriter writer = new XMLWriter(out);
        writer.writeStartProcessingInstruction("xml");
        writer.writeProcessingInstructionContent("version=\"1.0\"");
        writer.writeEndProcessingInstruction();
        writer.writeStartElement("r");
        writer.writeStartProcessingInstruction("xml-stylesheet");
        writer.writeEndProcessingInstruction();
        String[] reserved = { "xml", "XML", "Xml" };
        for (int i = 0; i < reserved.length; i++) {
            try {
                writer.writeStartProcessingInstruction(reserved[i]);
                fail(reserved[i]);
            } catch (IOException e) {
                // expected
            }
        }
        writer.writeEndElement();
        writer.close();
        assertParses(out.toByteArray());
    }

    // ===== Document type declarations =====

    private interface Declaration {
        void write(XMLWriter writer) throws IOException;
    }

    private static void assertDeclarationRefused(Declaration declaration) throws IOException {
        XMLWriter writer = new XMLWriter(new ByteArrayOutputStream());
        writer.writeStartDTD("r", null, null);
        try {
            declaration.write(writer);
            fail();
        } catch (IOException e) {
            // expected
        }
    }

    @Test
    public void invalidDeclarationsAreRefused() throws Exception {
        assertDeclarationRefused(new Declaration() {
            @Override
            public void write(XMLWriter writer) throws IOException {
                writer.writeElementDecl("a b", "EMPTY");
            }
        });
        assertDeclarationRefused(new Declaration() {
            @Override
            public void write(XMLWriter writer) throws IOException {
                writer.writeAttributeDecl("a", "b>", "CDATA", "#IMPLIED", null);
            }
        });
        assertDeclarationRefused(new Declaration() {
            @Override
            public void write(XMLWriter writer) throws IOException {
                writer.writeInternalEntityDecl("e", "\u0000");
            }
        });
        assertDeclarationRefused(new Declaration() {
            @Override
            public void write(XMLWriter writer) throws IOException {
                writer.writeExternalEntityDecl("e e", null, "e.ent");
            }
        });
        assertDeclarationRefused(new Declaration() {
            @Override
            public void write(XMLWriter writer) throws IOException {
                writer.writeNotationDecl("n", null, "a\u0000");
            }
        });
        assertDeclarationRefused(new Declaration() {
            @Override
            public void write(XMLWriter writer) throws IOException {
                writer.writeUnparsedEntityDecl("e", null, "e.gif", "n n");
            }
        });
    }

    @Test
    public void parameterEntitiesAreDeclared() throws Exception {
        XMLWriter writer = new XMLWriter(new ByteArrayOutputStream());
        writer.writeStartDTD("r", null, null);
        writer.writeInternalEntityDecl("%p", "value");
        writer.writeExternalEntityDecl("%q", null, "q.ent");
        writer.writeEndDTD();
    }
}
