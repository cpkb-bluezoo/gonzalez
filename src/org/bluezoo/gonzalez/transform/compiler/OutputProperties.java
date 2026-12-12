/*
 * OutputProperties.java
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

package org.bluezoo.gonzalez.transform.compiler;

import java.util.*;

/**
 * Output serialization properties (from xsl:output).
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 */
public final class OutputProperties {

    /**
     * Output serialization method.
     *
     * <p>Determines how the result tree is serialized to output.
     *
     * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
     */
    public enum Method {
        /** XML output method - produces well-formed XML. */
        XML,
        /** HTML output method - uses HTML-specific serialization rules. */
        HTML,
        /** Text output method - outputs only text content. */
        TEXT,
        /** JSON output method - serializes sequences as JSON. */
        JSON,
        /** Adaptive output method - serializes sequences using XPath-like notation. */
        ADAPTIVE
    }

    // Null where nothing has been specified, so that merging copies only
    // what a declaration says
    private Method method;
    private String version;
    private String encoding;
    private Boolean omitXmlDeclaration;
    private String standalone;
    private String doctypePublic;
    private String doctypeSystem;
    private Boolean undeclarePrefixes;
    private String normalizationForm;
    private String htmlVersion;
    private final Set<String> cdataSectionElements = new TreeSet<>();
    private Boolean indent;
    private String mediaType;
    private Boolean allowDuplicateNames;
    private List<String> useCharacterMaps = new ArrayList<>();

    /**
     * Creates a new OutputProperties with default values.
     */
    public OutputProperties() {}

    /**
     * Returns the output method.
     *
     * @return the output method (XML, HTML, or TEXT)
     */
    public Method getMethod() {
        return (method != null) ? method : Method.XML;
    }

    /**
     * Sets the output method.
     *
     * @param method the output method
     */
    public void setMethod(Method method) {
        this.method = method;
    }

    /**
     * Sets the output method from a string value.
     *
     * @param method the method name ("xml", "html", or "text", case-insensitive)
     */
    public void setMethod(String method) {
        if ("xml".equalsIgnoreCase(method) || "xhtml".equalsIgnoreCase(method)) {
            this.method = Method.XML;
        } else if ("html".equalsIgnoreCase(method)) {
            this.method = Method.HTML;
        } else if ("text".equalsIgnoreCase(method)) {
            this.method = Method.TEXT;
        } else if ("json".equalsIgnoreCase(method)) {
            this.method = Method.JSON;
        } else if ("adaptive".equalsIgnoreCase(method)) {
            this.method = Method.ADAPTIVE;
        }
    }

    /**
     * Returns the XML version string.
     *
     * @return the version (e.g., "1.0")
     */
    public String getVersion() {
        return (version != null) ? version : "1.0";
    }

    /**
     * Sets the XML version string.
     *
     * @param version the version string
     */
    public void setVersion(String version) {
        this.version = version;
    }

    /**
     * Returns the character encoding.
     *
     * @return the encoding (e.g., "UTF-8")
     */
    public String getEncoding() {
        return (encoding != null) ? encoding : "UTF-8";
    }

    /**
     * Sets the character encoding.
     *
     * @param encoding the encoding name
     */
    public void setEncoding(String encoding) {
        this.encoding = encoding;
    }

    /**
     * Returns whether the XML declaration should be omitted.
     *
     * @return true if the XML declaration should be omitted
     */
    public boolean isOmitXmlDeclaration() {
        return Boolean.TRUE.equals(omitXmlDeclaration);
    }

    /**
     * Sets whether the XML declaration should be omitted.
     *
     * @param omitXmlDeclaration true to omit the XML declaration
     */
    public void setOmitXmlDeclaration(boolean omitXmlDeclaration) {
        this.omitXmlDeclaration = omitXmlDeclaration;
    }

    /**
     * Returns whether the document is standalone.
     *
     * @return true if standalone="yes" should be included
     */
    public boolean isStandalone() {
        return "yes".equals(standalone);
    }

    /**
     * Sets whether the document is standalone.
     *
     * @param standalone true for standalone="yes"
     */
    public void setStandalone(boolean standalone) {
        this.standalone = standalone ? "yes" : "no";
    }

    /**
     * Returns the standalone parameter.
     *
     * @return "yes" or "no" to declare it in the XML declaration, or
     *         "omit" to say nothing
     */
    public String getStandalone() {
        return (standalone != null) ? standalone : "omit";
    }

    /**
     * Sets the standalone parameter.
     *
     * @param standalone "yes", "no" or "omit"
     */
    public void setStandalone(String standalone) {
        this.standalone = standalone;
    }

    /**
     * Returns the public identifier for the DOCTYPE declaration.
     *
     * @return the public identifier, or null
     */
    public String getDoctypePublic() {
        return doctypePublic;
    }

    /**
     * Sets the public identifier for the DOCTYPE declaration.
     *
     * @param doctypePublic the public identifier
     */
    public void setDoctypePublic(String doctypePublic) {
        this.doctypePublic = doctypePublic;
    }

    /**
     * Returns the system identifier for the DOCTYPE declaration.
     *
     * @return the system identifier, or null
     */
    public String getDoctypeSystem() {
        return doctypeSystem;
    }

    /**
     * Sets the system identifier for the DOCTYPE declaration.
     *
     * @param doctypeSystem the system identifier
     */
    public void setDoctypeSystem(String doctypeSystem) {
        this.doctypeSystem = doctypeSystem;
    }

    /**
     * Returns the set of element names that should be output as CDATA sections.
     *
     * @return immutable set of element names
     */
    public Set<String> getCdataSectionElements() {
        return Collections.unmodifiableSet(cdataSectionElements);
    }

    /**
     * Adds an element name to the CDATA section elements list.
     *
     * @param element the element name (in Clark notation {uri}localName)
     */
    public void addCdataSectionElement(String element) {
        cdataSectionElements.add(element);
    }

    /**
     * Replaces the CDATA section element names.
     *
     * @param elements the element names (in Clark notation {uri}localName)
     */
    public void setCdataSectionElements(Collection<String> elements) {
        cdataSectionElements.clear();
        cdataSectionElements.addAll(elements);
    }

    /**
     * Returns whether namespaces no longer in scope are to be undeclared.
     *
     * @return true if undeclare-prefixes was given
     */
    public boolean isUndeclarePrefixes() {
        return Boolean.TRUE.equals(undeclarePrefixes);
    }

    /**
     * Sets whether namespaces no longer in scope are to be undeclared.
     *
     * @param undeclarePrefixes the value of undeclare-prefixes
     */
    public void setUndeclarePrefixes(boolean undeclarePrefixes) {
        this.undeclarePrefixes = Boolean.valueOf(undeclarePrefixes);
    }

    /**
     * Returns the Unicode normalization form asked for.
     *
     * @return the form, or null if none was specified
     */
    public String getNormalizationForm() {
        return normalizationForm;
    }

    /**
     * Sets the Unicode normalization form asked for.
     *
     * @param normalizationForm the form
     */
    public void setNormalizationForm(String normalizationForm) {
        this.normalizationForm = normalizationForm;
    }

    /**
     * Returns the version of HTML for the HTML output method: html-version
     * if that was specified, and otherwise version.
     *
     * @return the version, or null if neither was specified
     */
    public String getHtmlVersion() {
        return (htmlVersion != null) ? htmlVersion : version;
    }

    /**
     * Sets the value of html-version.
     *
     * @param htmlVersion the version of HTML
     */
    public void setHtmlVersion(String htmlVersion) {
        this.htmlVersion = htmlVersion;
    }

    /**
     * Returns whether output should be indented.
     *
     * @return true if indentation is enabled
     */
    public boolean isIndent() {
        return Boolean.TRUE.equals(indent);
    }

    /**
     * Sets whether output should be indented.
     *
     * @param indent true to enable indentation
     */
    public void setIndent(boolean indent) {
        this.indent = indent;
    }

    /**
     * Returns the media type (MIME type) for the output.
     *
     * @return the media type, or null
     */
    public String getMediaType() {
        return mediaType;
    }

    /**
     * Sets the media type (MIME type) for the output.
     *
     * @param mediaType the media type
     */
    public void setMediaType(String mediaType) {
        this.mediaType = mediaType;
    }

    /**
     * Returns whether duplicate names are allowed in JSON serialization.
     *
     * @return true if duplicate names are allowed
     */
    public boolean isAllowDuplicateNames() {
        return Boolean.TRUE.equals(allowDuplicateNames);
    }

    /**
     * Sets whether duplicate names are allowed in JSON serialization.
     *
     * @param allow true to allow duplicate names
     */
    public void setAllowDuplicateNames(boolean allow) {
        this.allowDuplicateNames = allow;
    }

    /**
     * Returns the list of character map names to use during serialization.
     *
     * @return immutable list of character map names
     */
    public List<String> getUseCharacterMaps() {
        return Collections.unmodifiableList(useCharacterMaps);
    }

    /**
     * Adds a character map name to use during serialization.
     *
     * @param mapName the name of the character map
     */
    public void addUseCharacterMap(String mapName) {
        if (mapName != null && !mapName.isEmpty()) {
            useCharacterMaps.add(mapName);
        }
    }

    /**
     * Sets the character map names to use during serialization.
     *
     * @param mapNames the list of character map names
     */
    public void setUseCharacterMaps(List<String> mapNames) {
        useCharacterMaps.clear();
        if (mapNames != null) {
            useCharacterMaps.addAll(mapNames);
        }
    }

    /**
     * Merges another OutputProperties into this one. What the other
     * specifies overrides what is in this one. The CDATA section elements
     * and character maps of both are kept.
     *
     * @param other the properties to merge
     */
    public void merge(OutputProperties other) {
        if (other.method != null) {
            this.method = other.method;
        }
        if (other.version != null) {
            this.version = other.version;
        }
        if (other.encoding != null) {
            this.encoding = other.encoding;
        }
        if (other.omitXmlDeclaration != null) {
            this.omitXmlDeclaration = other.omitXmlDeclaration;
        }
        if (other.standalone != null) {
            this.standalone = other.standalone;
        }
        if (other.doctypePublic != null) {
            this.doctypePublic = other.doctypePublic;
        }
        if (other.doctypeSystem != null) {
            this.doctypeSystem = other.doctypeSystem;
        }
        this.cdataSectionElements.addAll(other.cdataSectionElements);
        if (other.undeclarePrefixes != null) {
            this.undeclarePrefixes = other.undeclarePrefixes;
        }
        if (other.normalizationForm != null) {
            this.normalizationForm = other.normalizationForm;
        }
        if (other.htmlVersion != null) {
            this.htmlVersion = other.htmlVersion;
        }
        if (other.indent != null) {
            this.indent = other.indent;
        }
        if (other.mediaType != null) {
            this.mediaType = other.mediaType;
        }
        if (!other.useCharacterMaps.isEmpty()) {
            this.useCharacterMaps.addAll(other.useCharacterMaps);
        }
        if (other.allowDuplicateNames != null) {
            this.allowDuplicateNames = other.allowDuplicateNames;
        }
    }

}
