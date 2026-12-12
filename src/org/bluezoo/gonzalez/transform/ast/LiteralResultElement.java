/*
 * LiteralResultElement.java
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

package org.bluezoo.gonzalez.transform.ast;

import org.bluezoo.gonzalez.transform.compiler.AttributeSet;
import org.bluezoo.gonzalez.transform.compiler.AttributeValueTemplate;
import org.bluezoo.gonzalez.transform.compiler.CompiledStylesheet;
import org.bluezoo.gonzalez.transform.compiler.StylesheetCompiler;
import org.bluezoo.gonzalez.transform.runtime.BufferOutputHandler;
import org.bluezoo.gonzalez.transform.runtime.OutputHandler;
import org.bluezoo.gonzalez.transform.runtime.OutputHandlerUtils;
import org.bluezoo.gonzalez.transform.runtime.SAXEventBuffer;
import org.bluezoo.gonzalez.transform.runtime.TransformContext;
import org.bluezoo.gonzalez.transform.xpath.expr.XPathException;
import org.bluezoo.gonzalez.transform.xpath.type.XPathResultTreeFragment;
import org.xml.sax.SAXException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A literal result element in an XSLT stylesheet.
 *
 * <p>Literal result elements are elements that are not in the XSLT namespace.
 * They are copied to the output with their attributes (after evaluating any
 * attribute value templates).
 *
 * <p>Example stylesheet content:
 * <pre>{@code
 * <html>
 *   <body>
 *     <h1><xsl:value-of select="title"/></h1>
 *   </body>
 * </html>
 * }</pre>
 *
 * <p>In this example, {@code <html>}, {@code <body>}, and {@code <h1>} are
 * literal result elements.
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 */
public final class LiteralResultElement implements XSLTNode {

    private final String namespaceURI;
    private final String localName;
    private final String prefix;
    private final Map<String, AttributeValueTemplate> attributes;
    private final Map<String, String> namespaceDeclarations;  // Explicit declarations to output
    private final Map<String, String> namespaceContext;       // Full namespace bindings for lookups
    private final List<String> useAttributeSets;
    private final SequenceNode content;
    private final StreamingCapability streamingCapability;
    
    // Type annotation (from xsl:type attribute)
    private final String typeNamespaceURI;
    private final String typeLocalName;
    /** Lazily: whether content declares xsl:variable / xsl:param. */
    private Boolean contentDeclaresLocalVariables;
    
    // XSLT 3.0 on-empty/on-non-empty support
    private final XSLTNode onEmptyNode;
    private final XSLTNode onNonEmptyNode;
    
    // XSLT 2.0+ inherit-namespaces
    private final boolean inheritNamespaces;

    /**
     * Creates a literal result element.
     *
     * @param namespaceURI the namespace URI (may be null)
     * @param localName the local name
     * @param prefix the namespace prefix (may be null)
     * @param attributes map of attribute name to AVT
     * @param namespaceDeclarations explicit namespace declarations to output
     * @param content the element content
     */
    public LiteralResultElement(String namespaceURI, String localName, String prefix,
                                Map<String, AttributeValueTemplate> attributes,
                                Map<String, String> namespaceDeclarations,
                                SequenceNode content) {
        this(namespaceURI, localName, prefix, attributes, namespaceDeclarations, 
             null, null, null, null, content);
    }

    /**
     * Creates a literal result element with attribute sets.
     *
     * @param namespaceURI the namespace URI (may be null)
     * @param localName the local name
     * @param prefix the namespace prefix (may be null)
     * @param attributes map of attribute name to AVT
     * @param namespaceDeclarations explicit namespace declarations to output
     * @param useAttributeSets list of attribute set names to apply
     * @param content the element content
     */
    public LiteralResultElement(String namespaceURI, String localName, String prefix,
                                Map<String, AttributeValueTemplate> attributes,
                                Map<String, String> namespaceDeclarations,
                                List<String> useAttributeSets,
                                SequenceNode content) {
        this(namespaceURI, localName, prefix, attributes, namespaceDeclarations, 
             null, useAttributeSets, null, null, content);
    }

    /**
     * Creates a literal result element with type annotation.
     *
     * @param namespaceURI the namespace URI (may be null)
     * @param localName the local name
     * @param prefix the namespace prefix (may be null)
     * @param attributes map of attribute name to AVT
     * @param namespaceDeclarations explicit namespace declarations to output
     * @param useAttributeSets list of attribute set names to apply
     * @param typeNamespaceURI the type annotation namespace URI (may be null)
     * @param typeLocalName the type annotation local name (may be null)
     * @param content the element content
     */
    public LiteralResultElement(String namespaceURI, String localName, String prefix,
                                Map<String, AttributeValueTemplate> attributes,
                                Map<String, String> namespaceDeclarations,
                                List<String> useAttributeSets,
                                String typeNamespaceURI,
                                String typeLocalName,
                                SequenceNode content) {
        this(namespaceURI, localName, prefix, attributes, namespaceDeclarations, 
             null, useAttributeSets, typeNamespaceURI, typeLocalName, content);
    }

    /**
     * Creates a literal result element with full namespace context.
     *
     * @param namespaceURI the namespace URI (may be null)
     * @param localName the local name
     * @param prefix the namespace prefix (may be null)
     * @param attributes map of attribute name to AVT
     * @param namespaceDeclarations explicit namespace declarations to output
     * @param namespaceContext full namespace bindings for attribute URI lookup
     * @param useAttributeSets list of attribute set names to apply
     * @param content the element content
     */
    public LiteralResultElement(String namespaceURI, String localName, String prefix,
                                Map<String, AttributeValueTemplate> attributes,
                                Map<String, String> namespaceDeclarations,
                                Map<String, String> namespaceContext,
                                List<String> useAttributeSets,
                                SequenceNode content) {
        this(namespaceURI, localName, prefix, attributes, namespaceDeclarations, 
             namespaceContext, useAttributeSets, null, null, content);
    }

    /**
     * Creates a literal result element with all options.
     *
     * @param namespaceURI the namespace URI (may be null)
     * @param localName the local name
     * @param prefix the namespace prefix (may be null)
     * @param attributes map of attribute name to AVT
     * @param namespaceDeclarations explicit namespace declarations to output
     * @param namespaceContext full namespace bindings for attribute URI lookup
     * @param useAttributeSets list of attribute set names to apply
     * @param typeNamespaceURI the type annotation namespace URI (may be null)
     * @param typeLocalName the type annotation local name (may be null)
     * @param content the element content
     */
    public LiteralResultElement(String namespaceURI, String localName, String prefix,
                                Map<String, AttributeValueTemplate> attributes,
                                Map<String, String> namespaceDeclarations,
                                Map<String, String> namespaceContext,
                                List<String> useAttributeSets,
                                String typeNamespaceURI,
                                String typeLocalName,
                                SequenceNode content) {
        this(namespaceURI, localName, prefix, attributes, namespaceDeclarations,
             namespaceContext, useAttributeSets, typeNamespaceURI, typeLocalName, content, null, null);
    }
    
    /**
     * Creates a literal result element with all options including on-empty/on-non-empty (XSLT 3.0).
     *
     * @param namespaceURI the namespace URI (may be null)
     * @param localName the local name
     * @param prefix the namespace prefix (may be null)
     * @param attributes map of attribute name to AVT (may be null)
     * @param namespaceDeclarations explicit namespace declarations to output (may be null)
     * @param useAttributeSets list of attribute set names to apply (may be null)
     * @param typeNamespaceURI the type annotation namespace URI (may be null)
     * @param typeLocalName the type annotation local name, or null for no annotation
     * @param content the element content (null for empty)
     * @param onEmptyNode the xsl:on-empty instruction (may be null); stored but not read by this class
     * @param onNonEmptyNode the xsl:on-non-empty instruction (may be null); stored but not read by this class
     */
    public LiteralResultElement(String namespaceURI, String localName, String prefix,
                                Map<String, AttributeValueTemplate> attributes,
                                Map<String, String> namespaceDeclarations,
                                List<String> useAttributeSets,
                                String typeNamespaceURI,
                                String typeLocalName,
                                SequenceNode content,
                                XSLTNode onEmptyNode,
                                XSLTNode onNonEmptyNode) {
        this(namespaceURI, localName, prefix, attributes, namespaceDeclarations,
             null, useAttributeSets, typeNamespaceURI, typeLocalName, content, onEmptyNode, onNonEmptyNode);
    }
    
    /**
     * Creates a literal result element with full options including on-empty/on-non-empty (XSLT 3.0).
     *
     * @param namespaceURI the namespace URI (may be null)
     * @param localName the local name
     * @param prefix the namespace prefix (may be null)
     * @param attributes map of attribute name to AVT (may be null)
     * @param namespaceDeclarations explicit namespace declarations to output (may be null)
     * @param namespaceContext full namespace bindings for attribute URI lookup, or null to use
     *         {@code namespaceDeclarations}
     * @param useAttributeSets list of attribute set names to apply (may be null)
     * @param typeNamespaceURI the type annotation namespace URI (may be null)
     * @param typeLocalName the type annotation local name, or null for no annotation
     * @param content the element content (null for empty)
     * @param onEmptyNode the xsl:on-empty instruction (may be null); stored but not read by this class
     * @param onNonEmptyNode the xsl:on-non-empty instruction (may be null); stored but not read by this class
     */
    public LiteralResultElement(String namespaceURI, String localName, String prefix,
                                Map<String, AttributeValueTemplate> attributes,
                                Map<String, String> namespaceDeclarations,
                                Map<String, String> namespaceContext,
                                List<String> useAttributeSets,
                                String typeNamespaceURI,
                                String typeLocalName,
                                SequenceNode content,
                                XSLTNode onEmptyNode,
                                XSLTNode onNonEmptyNode) {
        this(namespaceURI, localName, prefix, attributes, namespaceDeclarations,
             namespaceContext, useAttributeSets, typeNamespaceURI, typeLocalName,
             content, onEmptyNode, onNonEmptyNode, true);
    }

    /**
     * Creates a literal result element with all options including inherit-namespaces (XSLT 2.0+).
     *
     * @param namespaceURI the namespace URI (may be null)
     * @param localName the local name
     * @param prefix the namespace prefix (may be null)
     * @param attributes map of attribute name to AVT (may be null)
     * @param namespaceDeclarations explicit namespace declarations to output (may be null)
     * @param useAttributeSets list of attribute set names to apply (may be null)
     * @param typeNamespaceURI the type annotation namespace URI (may be null)
     * @param typeLocalName the type annotation local name, or null for no annotation
     * @param content the element content (null for empty)
     * @param onEmptyNode the xsl:on-empty instruction (may be null); stored but not read by this class
     * @param onNonEmptyNode the xsl:on-non-empty instruction (may be null); stored but not read by this class
     * @param inheritNamespaces false if child elements are not to inherit this element's namespaces
     */
    public LiteralResultElement(String namespaceURI, String localName, String prefix,
                                Map<String, AttributeValueTemplate> attributes,
                                Map<String, String> namespaceDeclarations,
                                List<String> useAttributeSets,
                                String typeNamespaceURI,
                                String typeLocalName,
                                SequenceNode content,
                                XSLTNode onEmptyNode,
                                XSLTNode onNonEmptyNode,
                                boolean inheritNamespaces) {
        this(namespaceURI, localName, prefix, attributes, namespaceDeclarations,
             null, useAttributeSets, typeNamespaceURI, typeLocalName,
             content, onEmptyNode, onNonEmptyNode, inheritNamespaces);
    }

    /**
     * Full constructor with all options.
     *
     * @param namespaceURI the namespace URI (may be null)
     * @param localName the local name
     * @param prefix the namespace prefix (may be null)
     * @param attributes map of attribute name to AVT (may be null)
     * @param namespaceDeclarations explicit namespace declarations to output (may be null)
     * @param namespaceContext full namespace bindings for attribute URI lookup, or null to use
     *         {@code namespaceDeclarations}
     * @param useAttributeSets list of attribute set names to apply (may be null)
     * @param typeNamespaceURI the type annotation namespace URI (may be null)
     * @param typeLocalName the type annotation local name, or null for no annotation
     * @param content the element content (null for empty)
     * @param onEmptyNode the xsl:on-empty instruction (may be null); stored but not read by this class
     * @param onNonEmptyNode the xsl:on-non-empty instruction (may be null); stored but not read by this class
     * @param inheritNamespaces false if child elements are not to inherit this element's namespaces
     */
    public LiteralResultElement(String namespaceURI, String localName, String prefix,
                                Map<String, AttributeValueTemplate> attributes,
                                Map<String, String> namespaceDeclarations,
                                Map<String, String> namespaceContext,
                                List<String> useAttributeSets,
                                String typeNamespaceURI,
                                String typeLocalName,
                                SequenceNode content,
                                XSLTNode onEmptyNode,
                                XSLTNode onNonEmptyNode,
                                boolean inheritNamespaces) {
        this.namespaceURI = namespaceURI != null ? namespaceURI : "";
        this.localName = localName;
        this.prefix = prefix;
        this.attributes = attributes != null ? 
            Collections.unmodifiableMap(new LinkedHashMap<>(attributes)) : 
            Collections.emptyMap();
        this.namespaceDeclarations = namespaceDeclarations != null ?
            Collections.unmodifiableMap(new LinkedHashMap<>(namespaceDeclarations)) :
            Collections.emptyMap();
        this.namespaceContext = namespaceContext != null ?
            Collections.unmodifiableMap(new LinkedHashMap<>(namespaceContext)) :
            this.namespaceDeclarations;
        this.useAttributeSets = useAttributeSets != null ?
            Collections.unmodifiableList(new ArrayList<>(useAttributeSets)) :
            Collections.emptyList();
        this.typeNamespaceURI = typeNamespaceURI;
        this.typeLocalName = typeLocalName;
        this.content = content != null ? content : SequenceNode.EMPTY;
        this.onEmptyNode = onEmptyNode;
        this.onNonEmptyNode = onNonEmptyNode;
        this.inheritNamespaces = inheritNamespaces;
        this.streamingCapability = computeStreamingCapability();
    }

    @Override
    public void execute(TransformContext context, OutputHandler output) throws SAXException {
        CompiledStylesheet stylesheet = context.getStylesheet();
        
        // Apply namespace alias to element if needed
        // Alias is looked up by the element's namespace URI
        String outputUri = OutputHandlerUtils.effectiveUri(namespaceURI);
        String outputPrefix = prefix;
        
        CompiledStylesheet.NamespaceAlias elementAlias = stylesheet.getNamespaceAlias(outputUri);
        if (elementAlias != null) {
            outputUri = elementAlias.resultUri;
            outputPrefix = elementAlias.resultPrefix;
        }
        
        // Build qualified name
        String qName;
        if (outputPrefix != null && !outputPrefix.isEmpty()) {
            qName = outputPrefix + ":" + localName;
        } else {
            qName = localName;
        }

        // Start element
        output.startElement(outputUri, localName, qName);

        // Set type annotation if present (from xsl:type)
        if (typeLocalName != null) {
            output.setElementType(typeNamespaceURI, typeLocalName);
        }

        // Output namespace declarations (with aliases applied)
        // Track which result namespace URIs we've declared
        Set<String> declaredResultUris = null;
        boolean declaredDefaultNs = false;
        
        for (Map.Entry<String, String> ns : namespaceDeclarations.entrySet()) {
            if (declaredResultUris == null) {
                declaredResultUris = new HashSet<String>();
            }
            String nsPrefix = ns.getKey();
            String nsUri = ns.getValue();
            
            // For namespace undeclarations (xmlns=""), only output if the element 
            // itself is in no namespace (needs to override parent's default namespace)
            if (nsUri == null || nsUri.isEmpty()) {
                // Only output default namespace undeclaration if this element is in no namespace
                if (nsPrefix.isEmpty() && outputUri.isEmpty()) {
                    output.namespace("", "");
                    declaredDefaultNs = true;
                }
                continue;
            }
            
            // Track if we're declaring a default namespace
            if (nsPrefix.isEmpty()) {
                declaredDefaultNs = true;
            }
            
            // Check if this namespace should be aliased
            CompiledStylesheet.NamespaceAlias nsAlias = stylesheet.getNamespaceAlias(nsUri);
            if (nsAlias != null) {
                // Don't output the stylesheet namespace declaration
                // Instead, we'll output the result namespace if needed
                // Skip xml prefix - it's implicitly bound and should never be declared
                if (!declaredResultUris.contains(nsAlias.resultUri) && 
                    !"xml".equals(nsAlias.resultPrefix)) {
                    output.namespace(nsAlias.resultPrefix, nsAlias.resultUri);
                    declaredResultUris.add(nsAlias.resultUri);
                }
            } else {
                // No alias - output as-is (skip xml prefix)
                if (!"xml".equals(nsPrefix)) {
                    output.namespace(nsPrefix, nsUri);
                }
            }
        }
        
        // For elements in no namespace, ensure we emit xmlns="" to override any 
        // inherited default namespace. The output handler will skip redundant declarations.
        if (outputUri.isEmpty() && !declaredDefaultNs) {
            output.namespace("", "");
        }
        
        // Ensure the element's result namespace is declared if aliased
        // Skip xml prefix - it's implicitly bound and should never be declared
        if (elementAlias != null && !"xml".equals(elementAlias.resultPrefix)
                && (declaredResultUris == null
                    || !declaredResultUris.contains(elementAlias.resultUri))) {
            output.namespace(elementAlias.resultPrefix, elementAlias.resultUri);
            if (declaredResultUris == null) {
                declaredResultUris = new HashSet<String>();
            }
            declaredResultUris.add(elementAlias.resultUri);
        }

        // Ensure element's own prefix has a namespace binding.
        // It may have been excluded by exclude-result-prefixes; if so, declare it as
        // an element prefix namespace (participates in fixup, not XTDE0430 checking).
        if (!outputUri.isEmpty()) {
            String effectivePrefix = outputPrefix != null ? outputPrefix : "";
            boolean prefixDeclared = namespaceDeclarations.containsKey(effectivePrefix);
            if (!prefixDeclared && (elementAlias == null || 
                !effectivePrefix.equals(elementAlias.resultPrefix))) {
                output.elementPrefixNamespace(effectivePrefix, outputUri);
            }
        }

        // Apply attribute sets first (can be overridden by explicit attributes)
        if (!useAttributeSets.isEmpty()) {
            for (String setName : useAttributeSets) {
                AttributeSet attrSet = stylesheet.getAttributeSet(setName);
                if (attrSet != null) {
                    attrSet.apply(context, output);
                }
            }
        }

        // Evaluate and output explicit attributes (override attribute set values)
        for (Map.Entry<String, AttributeValueTemplate> attr : attributes.entrySet()) {
            String name = attr.getKey();
            String value;
            try {
                value = attr.getValue().evaluate(context);
            } catch (XPathException e) {
                throw new SAXException("Error evaluating attribute value template: " + e.getMessage(), e);
            }
            
            // Determine attribute namespace and apply alias if needed
            String attrUri = "";
            String attrLocalName = name;
            String attrQName = name;
            
            int colonPos = name.indexOf(':');
            if (colonPos > 0) {
                String attrPrefix = name.substring(0, colonPos);
                attrLocalName = name.substring(colonPos + 1);
                
                // Look up the namespace URI for this prefix (use full context)
                // The xml prefix is always implicitly bound
                if ("xml".equals(attrPrefix)) {
                    attrUri = "http://www.w3.org/XML/1998/namespace";
                } else {
                    attrUri = namespaceContext.getOrDefault(attrPrefix, "");
                }
                
                // Check for alias
                CompiledStylesheet.NamespaceAlias attrAlias = stylesheet.getNamespaceAlias(attrUri);
                if (attrAlias != null) {
                    attrUri = attrAlias.resultUri;
                    if (attrAlias.resultPrefix != null && !attrAlias.resultPrefix.isEmpty()) {
                        attrQName = attrAlias.resultPrefix + ":" + attrLocalName;
                        // Ensure the aliased namespace is declared (unless it's xml)
                        if (!"xml".equals(attrAlias.resultPrefix)
                                && (declaredResultUris == null
                                    || !declaredResultUris.contains(attrAlias.resultUri))) {
                            output.namespace(attrAlias.resultPrefix, attrAlias.resultUri);
                            if (declaredResultUris == null) {
                                declaredResultUris = new HashSet<String>();
                            }
                            declaredResultUris.add(attrAlias.resultUri);
                        }
                    } else {
                        attrQName = attrLocalName;
                    }
                }
            }
            
            output.attribute(attrUri, attrLocalName, attrQName, value);
        }

        // Execute content (reset atomic separator since we're starting fresh content)
        output.setAtomicValuePending(false);
        output.setInAttributeContent(false);
        
        if (!inheritNamespaces) {
            output.setInheritNamespaces(false);
        }
        try {
            // Push variable scope only when content declares locals, so
            // variables don't leak to following siblings after the element.
            TransformContext scopedContext = contentNeedsLocalScope()
                ? context.pushVariableScope()
                : context;
            content.executeWithOnEmptySupport(scopedContext, output, content.hasOnEmptyOrOnNonEmpty());
        } finally {
            if (!inheritNamespaces) {
                output.setInheritNamespaces(true);
            }
        }

        // End element
        output.endElement(outputUri, localName, qName);
    }

    private boolean contentNeedsLocalScope() {
        Boolean cached = contentDeclaresLocalVariables;
        if (cached != null) {
            return cached.booleanValue();
        }
        boolean needs = LocalVariableDetector.declaresLocalVariables(content);
        contentDeclaresLocalVariables = Boolean.valueOf(needs);
        return needs;
    }

    @Override
    public StreamingCapability getStreamingCapability() {
        return streamingCapability;
    }

    private StreamingCapability computeStreamingCapability() {
        // Check AVTs for streaming capability
        StreamingCapability result = content.getStreamingCapability();
        for (AttributeValueTemplate avt : attributes.values()) {
            StreamingCapability avtCap = avt.getStreamingCapability();
            if (avtCap.ordinal() > result.ordinal()) {
                result = avtCap;
            }
        }
        return result;
    }

    /**
     * Returns the namespace URI.
     *
     * @return the namespace URI (may be empty)
     */
    public String getNamespaceURI() {
        return namespaceURI;
    }

    /**
     * Returns the local name.
     *
     * @return the local name
     */
    public String getLocalName() {
        return localName;
    }

    /**
     * Returns the prefix.
     *
     * @return the prefix, or null
     */
    public String getPrefix() {
        return prefix;
    }

    /**
     * Returns the attributes.
     *
     * @return map of attribute name to AVT (immutable)
     */
    public Map<String, AttributeValueTemplate> getAttributes() {
        return attributes;
    }

    /**
     * Returns the content.
     *
     * @return the content sequence
     */
    public SequenceNode getContent() {
        return content;
    }

    /**
     * Returns the names of the attribute sets applied to this element.
     *
     * @return the attribute set names (immutable, possibly empty)
     */
    public List<String> getUseAttributeSets() {
        return useAttributeSets;
    }

    /**
     * Returns the type annotation namespace URI.
     *
     * @return the type namespace URI, or null if not annotated
     */
    public String getTypeNamespaceURI() {
        return typeNamespaceURI;
    }

    /**
     * Returns the type annotation local name.
     *
     * @return the type local name, or null if not annotated
     */
    public String getTypeLocalName() {
        return typeLocalName;
    }

    /**
     * Returns true if this element has a type annotation.
     *
     * @return true if type annotated
     */
    public boolean hasTypeAnnotation() {
        return typeLocalName != null;
    }

    @Override
    public String toString() {
        String qName = OutputHandlerUtils.buildQName(prefix, localName);
        return "LiteralResultElement[" + qName + "]";
    }

    /**
     * Output handler that detects whether content was produced for xsl:on-empty support.
     * Attributes and namespaces are forwarded to the parent handler (they apply to the
     * containing element), while other content is buffered.
     */
    private static class OnEmptyDetectingHandler implements OutputHandler {
        private final OutputHandler parent;
        private final SAXEventBuffer buffer;
        private final BufferOutputHandler bufferHandler;
        private boolean hasContent = false;

        OnEmptyDetectingHandler(OutputHandler parent, SAXEventBuffer buffer) {
            this.parent = parent;
            this.buffer = buffer;
            this.bufferHandler = new BufferOutputHandler(buffer);
        }

        boolean hasContent() {
            return hasContent || !buffer.isEmpty();
        }

        @Override
        public void startDocument() throws SAXException {
            bufferHandler.startDocument();
        }

        @Override
        public void endDocument() throws SAXException {
            bufferHandler.endDocument();
        }

        @Override
        public void startElement(String namespaceURI, String localName, String qName) throws SAXException {
            hasContent = true;
            bufferHandler.startElement(namespaceURI, localName, qName);
        }

        @Override
        public void endElement(String namespaceURI, String localName, String qName) throws SAXException {
            bufferHandler.endElement(namespaceURI, localName, qName);
        }

        @Override
        public void attribute(String namespaceURI, String localName, String qName, String value) throws SAXException {
            // Attributes go to the parent element (they're part of the containing element's output)
            // and count as content for on-empty purposes
            hasContent = true;
            parent.attribute(namespaceURI, localName, qName, value);
        }

        @Override
        public void namespace(String prefix, String uri) throws SAXException {
            // Namespace declarations go to the parent element and count as content
            hasContent = true;
            parent.namespace(prefix, uri);
        }

        @Override
        public void characters(String text) throws SAXException {
            if (text != null && !text.isEmpty()) {
                hasContent = true;
                bufferHandler.characters(text);
            }
        }

        @Override
        public void charactersRaw(String text) throws SAXException {
            if (text != null && !text.isEmpty()) {
                hasContent = true;
                bufferHandler.charactersRaw(text);
            }
        }

        @Override
        public void comment(String text) throws SAXException {
            hasContent = true;
            bufferHandler.comment(text);
        }

        @Override
        public void processingInstruction(String target, String data) throws SAXException {
            hasContent = true;
            bufferHandler.processingInstruction(target, data);
        }

        @Override
        public void flush() throws SAXException {
            bufferHandler.flush();
        }

        @Override
        public void setElementType(String namespaceURI, String localName) throws SAXException {
            // Type annotations for attributes go to parent
            parent.setElementType(namespaceURI, localName);
        }

        @Override
        public void setAttributeType(String namespaceURI, String localName) throws SAXException {
            parent.setAttributeType(namespaceURI, localName);
        }

        @Override
        public void setAtomicValuePending(boolean pending) throws SAXException {
            bufferHandler.setAtomicValuePending(pending);
        }

        @Override
        public boolean isAtomicValuePending() {
            return bufferHandler.isAtomicValuePending();
        }

        @Override
        public void setInAttributeContent(boolean inAttributeContent) throws SAXException {
            bufferHandler.setInAttributeContent(inAttributeContent);
        }

        @Override
        public boolean isInAttributeContent() {
            return bufferHandler.isInAttributeContent();
        }
    }

}
