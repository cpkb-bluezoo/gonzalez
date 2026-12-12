/*
 * SAXEventBuffer.java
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

import org.xml.sax.*;
import org.xml.sax.ext.LexicalHandler;
import org.xml.sax.helpers.AttributesImpl;

import java.util.ArrayList;
import java.util.List;

import org.bluezoo.gonzalez.transform.xpath.type.XPathValue;

/**
 * Buffer for capturing and replaying SAX events.
 *
 * <p>This buffer stores a sequence of SAX events that can be replayed
 * multiple times. It's used for:
 * <ul>
 *   <li>Building result tree fragments from template content</li>
 *   <li>Buffering subtrees for non-streamable operations</li>
 *   <li>Implementing xsl:variable with content</li>
 * </ul>
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 */
public final class SAXEventBuffer implements ContentHandler, LexicalHandler {

    /**
     * Base class for stored events.
     */
    private abstract static class Event {
        abstract void replay(ContentHandler handler) throws SAXException;
        
        // Optional method for replaying lexical events
        void replayLexical(LexicalHandler handler) throws SAXException {
            // Default: do nothing (most events are content events)
        }
    }

    private static class StartDocument extends Event {
        @Override void replay(ContentHandler h) throws SAXException { h.startDocument(); }
    }

    private static class EndDocument extends Event {
        @Override void replay(ContentHandler h) throws SAXException { h.endDocument(); }
    }

    private static class StartPrefixMapping extends Event {
        final String prefix, uri;
        StartPrefixMapping(String prefix, String uri) {
            this.prefix = prefix;
            this.uri = uri;
        }
        @Override void replay(ContentHandler h) throws SAXException {
            h.startPrefixMapping(prefix, uri);
        }
    }

    private static class EndPrefixMapping extends Event {
        final String prefix;
        EndPrefixMapping(String prefix) { this.prefix = prefix; }
        @Override void replay(ContentHandler h) throws SAXException {
            h.endPrefixMapping(prefix);
        }
    }

    private static class StartElement extends Event {
        final String uri, localName, qName;
        final Attributes atts;
        final String typeNamespaceURI;  // Type annotation namespace for element
        final String typeLocalName;     // Type annotation local name for element
        final List<String[]> attributeTypes; // Type annotations for attributes [ns, local]
        
        StartElement(String uri, String localName, String qName, Attributes atts) {
            this(uri, localName, qName, atts, null, null, null);
        }
        
        StartElement(String uri, String localName, String qName, Attributes atts,
                     String typeNamespaceURI, String typeLocalName) {
            this(uri, localName, qName, atts, typeNamespaceURI, typeLocalName, null);
        }
        
        StartElement(String uri, String localName, String qName, Attributes atts,
                     String typeNamespaceURI, String typeLocalName, 
                     List<String[]> attributeTypes) {
            this.uri = uri;
            this.localName = localName;
            this.qName = qName;
            this.atts = new AttributesImpl(atts);
            this.typeNamespaceURI = typeNamespaceURI;
            this.typeLocalName = typeLocalName;
            // Copy attribute types
            if (attributeTypes != null && !attributeTypes.isEmpty()) {
                this.attributeTypes = new ArrayList<>(attributeTypes);
            } else {
                this.attributeTypes = null;
            }
        }
        
        @Override void replay(ContentHandler h) throws SAXException {
            h.startElement(uri, localName, qName, atts);
        }
        
        /** Returns the type annotation for an attribute by index, or null if none. */
        String[] getAttributeType(int index) {
            if (attributeTypes != null && index < attributeTypes.size()) {
                return attributeTypes.get(index);
            }
            return null;
        }
    }

    private static class EndElement extends Event {
        final String uri, localName, qName;
        EndElement(String uri, String localName, String qName) {
            this.uri = uri;
            this.localName = localName;
            this.qName = qName;
        }
        @Override void replay(ContentHandler h) throws SAXException {
            h.endElement(uri, localName, qName);
        }
    }

    private static class Characters extends Event {
        final char[] ch;
        final int start, length;
        Characters(char[] ch, int start, int length) {
            this.ch = new char[length];
            System.arraycopy(ch, start, this.ch, 0, length);
            this.start = 0;
            this.length = length;
        }
        @Override void replay(ContentHandler h) throws SAXException {
            h.characters(ch, start, length);
        }
    }

    private static class IgnorableWhitespace extends Event {
        final char[] ch;
        final int start, length;
        IgnorableWhitespace(char[] ch, int start, int length) {
            this.ch = new char[length];
            System.arraycopy(ch, start, this.ch, 0, length);
            this.start = 0;
            this.length = length;
        }
        @Override void replay(ContentHandler h) throws SAXException {
            h.ignorableWhitespace(ch, start, length);
        }
    }

    private static class ProcessingInstruction extends Event {
        final String target, data;
        ProcessingInstruction(String target, String data) {
            this.target = target;
            this.data = data;
        }
        @Override void replay(ContentHandler h) throws SAXException {
            h.processingInstruction(target, data);
        }
    }

    private static class SkippedEntity extends Event {
        final String name;
        SkippedEntity(String name) { this.name = name; }
        @Override void replay(ContentHandler h) throws SAXException {
            h.skippedEntity(name);
        }
    }

    // Lexical event classes
    private static class Comment extends Event {
        final char[] ch;
        final int start, length;
        Comment(char[] ch, int start, int length) {
            this.ch = new char[length];
            System.arraycopy(ch, start, this.ch, 0, length);
            this.start = 0;
            this.length = length;
        }
        @Override void replay(ContentHandler h) throws SAXException {
            // Comments need LexicalHandler
            if (h instanceof LexicalHandler) {
                ((LexicalHandler) h).comment(ch, start, length);
            }
        }
        @Override void replayLexical(LexicalHandler h) throws SAXException {
            h.comment(ch, start, length);
        }
    }

    /**
     * Event representing a typed XPath value (e.g., a map, array, or other
     * non-SAX-serializable item). Preserved as-is through buffering.
     */
    static class XPathValueEvent extends Event {
        final XPathValue value;
        XPathValueEvent(XPathValue value) {
            this.value = value;
        }
        @Override void replay(ContentHandler h) throws SAXException {
            if (h instanceof XPathValueHandler) {
                ((XPathValueHandler) h).xpathValue(value);
            }
        }
    }

    /**
     * Extended ContentHandler that can receive typed XPath values.
     */
    public interface XPathValueHandler extends ContentHandler {
        /**
         * Receives a typed value at its place among the replayed events.
         *
         * @param value the value
         * @throws SAXException if the handler cannot process the value
         */
        void xpathValue(XPathValue value) throws SAXException;
    }

    /**
     * Stores a typed XPath value event (for non-SAX-serializable items like maps).
     *
     * @param value the value; ignored if null or if recording has stopped
     */
    public void xpathValue(XPathValue value) {
        if (recording && value != null) {
            events.add(new XPathValueEvent(value));
        }
    }

    private final List<Event> events = new ArrayList<>();
    private boolean recording = true;

    /**
     * Creates a new event buffer.
     */
    public SAXEventBuffer() {
    }

    /**
     * Returns true if the buffer is empty.
     *
     * @return true if no events stored
     */
    public boolean isEmpty() {
        return events.isEmpty();
    }

    /**
     * Returns true if this buffer contains meaningful content: elements,
     * non-zero-length text, comments, or PIs. Zero-length text nodes
     * and document start/end markers alone are not meaningful.
     *
     * @return true if there is meaningful content
     */
    public boolean hasNonEmptyContent() {
        for (int i = 0; i < events.size(); i++) {
            Event e = events.get(i);
            if (e instanceof StartElement) {
                return true;
            }
            if (e instanceof ProcessingInstruction) {
                return true;
            }
            if (e instanceof Comment) {
                return true;
            }
            if (e instanceof Characters) {
                Characters c = (Characters) e;
                if (c.length > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Returns the number of events stored.
     *
     * @return the event count
     */
    public int size() {
        return events.size();
    }

    /**
     * Clears all stored events.
     */
    public void clear() {
        events.clear();
    }

    /**
     * Stops recording and prepares for replay.
     */
    public void stopRecording() {
        recording = false;
    }

    /**
     * Replays all stored events to a content handler.
     * Includes startDocument and endDocument events.
     *
     * @param handler the target content handler
     * @throws SAXException if replay fails
     */
    public void replay(ContentHandler handler) throws SAXException {
        for (Event event : events) {
            event.replay(handler);
        }
    }

    /**
     * Replays events without startDocument/endDocument.
     * Useful for replaying a fragment into an existing document.
     *
     * @param handler the target content handler
     * @throws SAXException if replay fails
     */
    public void replayContent(ContentHandler handler) throws SAXException {
        for (Event event : events) {
            if (!(event instanceof StartDocument) && !(event instanceof EndDocument)) {
                event.replay(handler);
            }
        }
    }

    /**
     * Handler interface that supports type annotations during replay.
     */
    public interface TypeAwareHandler extends ContentHandler {
        /**
         * Called to set type annotation for the current element.
         *
         * @param namespaceURI the type namespace URI
         * @param localName the type local name
         */
        void setElementType(String namespaceURI, String localName);
        
        /**
         * Called to set type annotation for an attribute.
         *
         * @param attrIndex the attribute index (0-based)
         * @param namespaceURI the type namespace URI
         * @param localName the type local name
         */
        default void setAttributeType(int attrIndex, String namespaceURI, String localName) {
            // Default implementation does nothing
        }
    }

    /**
     * Replays events to a type-aware handler, passing type annotations.
     * If the handler implements TypeAwareHandler, type annotations for
     * elements and attributes are passed through.
     *
     * @param handler the target handler (may implement TypeAwareHandler)
     * @throws SAXException if replay fails
     */
    public void replayContentWithTypes(ContentHandler handler) throws SAXException {
        TypeAwareHandler typeHandler = (handler instanceof TypeAwareHandler) 
            ? (TypeAwareHandler) handler : null;
        
        for (Event event : events) {
            if (event instanceof StartDocument || event instanceof EndDocument) {
                continue;
            }
            event.replay(handler);
            
            // If this was a StartElement with type annotation, notify the handler
            if (typeHandler != null && event instanceof StartElement) {
                StartElement se = (StartElement) event;
                // Element type annotation
                if (se.typeLocalName != null) {
                    typeHandler.setElementType(se.typeNamespaceURI, se.typeLocalName);
                }
                // Attribute type annotations
                if (se.attributeTypes != null) {
                    for (int i = 0; i < se.attributeTypes.size(); i++) {
                        String[] attrType = se.attributeTypes.get(i);
                        if (attrType != null) {
                            typeHandler.setAttributeType(i, attrType[0], attrType[1]);
                        }
                    }
                }
            }
        }
    }

    // ContentHandler implementation

    @Override
    public void setDocumentLocator(Locator locator) {
        // Locator is not stored
    }

    @Override
    public void startDocument() throws SAXException {
        if (recording) {
            events.add(new StartDocument());
        }
    }

    @Override
    public void endDocument() throws SAXException {
        if (recording) {
            events.add(new EndDocument());
        }
    }

    @Override
    public void startPrefixMapping(String prefix, String uri) throws SAXException {
        if (recording) {
            events.add(new StartPrefixMapping(prefix, uri));
        }
    }

    @Override
    public void endPrefixMapping(String prefix) throws SAXException {
        if (recording) {
            events.add(new EndPrefixMapping(prefix));
        }
    }

    @Override
    public void startElement(String uri, String localName, String qName, Attributes atts) 
            throws SAXException {
        if (recording) {
            events.add(new StartElement(uri, localName, qName, atts));
        }
    }

    /**
     * Records a startElement with element type annotation.
     *
     * @param uri the element namespace URI
     * @param localName the element local name
     * @param qName the element qualified name
     * @param atts the element attributes
     * @param typeNamespaceURI the type annotation namespace URI
     * @param typeLocalName the type annotation local name
     * @throws SAXException if recording fails
     */
    public void startElementWithType(String uri, String localName, String qName, Attributes atts,
            String typeNamespaceURI, String typeLocalName) throws SAXException {
        if (recording) {
            events.add(new StartElement(uri, localName, qName, atts, 
                typeNamespaceURI, typeLocalName));
        }
    }

    /**
     * Records a startElement with element and attribute type annotations.
     *
     * @param uri the element namespace URI
     * @param localName the element local name
     * @param qName the element qualified name
     * @param atts the element attributes
     * @param typeNamespaceURI the element type annotation namespace URI
     * @param typeLocalName the element type annotation local name
     * @param attributeTypes list of attribute type annotations [namespaceURI, localName] by index
     * @throws SAXException if recording fails
     */
    public void startElementWithTypes(String uri, String localName, String qName, Attributes atts,
            String typeNamespaceURI, String typeLocalName, 
            List<String[]> attributeTypes) throws SAXException {
        if (recording) {
            events.add(new StartElement(uri, localName, qName, atts, 
                typeNamespaceURI, typeLocalName, attributeTypes));
        }
    }

    @Override
    public void endElement(String uri, String localName, String qName) throws SAXException {
        if (recording) {
            events.add(new EndElement(uri, localName, qName));
        }
    }

    @Override
    public void characters(char[] ch, int start, int length) throws SAXException {
        if (recording) {
            events.add(new Characters(ch, start, length));
        }
    }

    @Override
    public void ignorableWhitespace(char[] ch, int start, int length) throws SAXException {
        if (recording) {
            events.add(new IgnorableWhitespace(ch, start, length));
        }
    }

    @Override
    public void processingInstruction(String target, String data) throws SAXException {
        if (recording) {
            events.add(new ProcessingInstruction(target, data));
        }
    }

    @Override
    public void skippedEntity(String name) throws SAXException {
        if (recording) {
            events.add(new SkippedEntity(name));
        }
    }

    /**
     * Returns the text content of all character events concatenated.
     * This extracts only text nodes, ignoring element structure.
     *
     * @return the concatenated text content
     */
    public String getTextContent() {
        StringBuilder sb = new StringBuilder();
        for (Event event : events) {
            if (event instanceof Characters) {
                Characters c = (Characters) event;
                sb.append(c.ch, c.start, c.length);
            }
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return getTextContent();
    }

    // LexicalHandler implementation

    @Override
    public void comment(char[] ch, int start, int length) throws SAXException {
        if (recording) {
            events.add(new Comment(ch, start, length));
        }
    }

    @Override
    public void startDTD(String name, String publicId, String systemId) throws SAXException {
        // DTD events not captured in RTF buffers
    }

    @Override
    public void endDTD() throws SAXException {
        // DTD events not captured in RTF buffers
    }

    @Override
    public void startEntity(String name) throws SAXException {
        // Entity boundary events not captured in RTF buffers
    }

    @Override
    public void endEntity(String name) throws SAXException {
        // Entity boundary events not captured in RTF buffers
    }

    @Override
    public void startCDATA() throws SAXException {
        // CDATA section markers not captured (content is captured as characters)
    }

    @Override
    public void endCDATA() throws SAXException {
        // CDATA section markers not captured
    }

}
