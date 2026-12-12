/*
 * NativeAttributeBuffer.java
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

package org.bluezoo.gonzalez.transform.runtime;

import java.nio.CharBuffer;
import java.util.ArrayList;
import java.util.List;

import org.xml.sax.SAXException;

/**
 * Pooled attribute assembly for streamed {@code startAttribute}/
 * {@code attributeValueContent} events.
 */
public final class NativeAttributeBuffer {

    /**
     * One buffered attribute. Instances are reused after {@link #clear()}.
     */
    public static final class Attr {
        /** The raw qualified name. */
        public String qName;
        /** The declared type, such as {@code CDATA} or {@code ID}. */
        public String type;
        /** The value, or null until its last chunk has been received. */
        public String value;
        /**
         * The namespace URI (empty if unprefixed). Null until {@link
         * #resolveAndCheckDuplicates} is called, and stays null for a
         * namespace declaration.
         */
        public String uri;
        /** The local name; set at the same time as {@link #uri}. */
        public String localName;
        /** The prefix, or null if there is none; set with {@link #uri}. */
        public String prefix;

        /**
         * Creates an empty attribute.
         */
        public Attr() {
        }
    }

    private final List<Attr> pool = new ArrayList<>();
    private int count;
    private Attr current;
    private boolean valueFirstChunk;
    private final StringBuilder valueBuilder = new StringBuilder();

    /**
     * Creates an empty buffer.
     */
    public NativeAttributeBuffer() {
    }

    /**
     * Discards the buffered attributes, keeping the objects for reuse.
     */
    public void clear() {
        count = 0;
        current = null;
    }

    /**
     * Returns the number of attributes started since the last {@link #clear()}.
     *
     * @return the attribute count
     */
    public int size() {
        return count;
    }

    /**
     * Returns a buffered attribute.
     *
     * @param index the position, from 0 to {@code size() - 1}
     * @return the attribute, valid until the buffer is next cleared and refilled
     */
    public Attr get(int index) {
        return pool.get(index);
    }

    /**
     * Starts a new attribute, whose value follows.
     *
     * @param name the raw qualified name
     * @param type the declared type
     */
    public void startAttribute(String name, String type) {
        Attr attr;
        if (count < pool.size()) {
            attr = pool.get(count);
        } else {
            attr = new Attr();
            pool.add(attr);
        }
        attr.qName = name;
        attr.type = type;
        attr.value = null;
        attr.uri = null;
        attr.localName = null;
        attr.prefix = null;
        current = attr;
        valueFirstChunk = true;
        count++;
    }

    /**
     * Appends a chunk to the value of the attribute last started.
     *
     * @param value the chunk; it is copied, so the buffer may be reused
     * @param end true if this chunk completes the value
     */
    public void attributeValueContent(CharBuffer value, boolean end) {
        if (valueFirstChunk && end) {
            current.value = value.toString();
            return;
        }
        if (valueFirstChunk) {
            valueBuilder.setLength(0);
            valueFirstChunk = false;
        }
        valueBuilder.append(value);
        if (end) {
            current.value = valueBuilder.toString();
        }
    }

    /**
     * Sets the namespace URI, local name and prefix of each attribute that is
     * not a namespace declaration, and checks that no two have the same
     * expanded name.
     *
     * @param bindings namespace URIs in scope on the element, keyed by prefix
     * @throws SAXException if a prefix is unbound or two attributes have the
     *                      same expanded name
     */
    public void resolveAndCheckDuplicates(java.util.Map<String, String> bindings)
            throws SAXException {
        for (int i = 0; i < count; i++) {
            Attr attr = pool.get(i);
            if (NativeExpandedNames.isNamespaceDeclaration(attr.qName)) {
                continue;
            }
            attr.prefix = NativeExpandedNames.extractPrefix(attr.qName);
            attr.localName = NativeExpandedNames.extractLocalName(attr.qName);
            attr.uri = NativeExpandedNames.resolveNamespaceURI(
                    attr.prefix, true, bindings);
            for (int j = 0; j < i; j++) {
                Attr other = pool.get(j);
                if (NativeExpandedNames.isNamespaceDeclaration(other.qName)) {
                    continue;
                }
                if (attr.uri.equals(other.uri)
                        && attr.localName.equals(other.localName)) {
                    throw new org.xml.sax.SAXParseException(
                            "Duplicate attribute by expanded name: {"
                                    + attr.uri + "}" + attr.localName,
                            null);
                }
            }
        }
    }
}
