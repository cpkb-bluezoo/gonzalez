/*
 * SerializationChecks.java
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

package org.bluezoo.gonzalez.transform.runtime;

import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;

import org.bluezoo.gonzalez.transform.compiler.OutputProperties;
import org.xml.sax.SAXException;

/**
 * The checks of XSLT and XQuery Serialization that can be made on the
 * serialization parameters, before anything is written.
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 */
public final class SerializationChecks {

    /**
     * The versions accepted for the HTML output method. 1.0 is not a
     * version of HTML, but is commonly written in XSLT 1.0 style sheets.
     */
    private static final double[] HTML_VERSIONS = { 1.0, 2.0, 3.2, 4.0, 4.01, 5.0 };

    private SerializationChecks() {
    }

    /**
     * Checks that output can be produced as the parameters ask.
     *
     * @param props the serialization parameters
     * @throws SAXException with the serialization error code if not
     */
    public static void checkParameters(OutputProperties props) throws SAXException {
        checkEncoding(props.getEncoding());
        checkNormalizationForm(props.getNormalizationForm());
        OutputProperties.Method method = props.getMethod();
        if (method == OutputProperties.Method.XML) {
            checkXml(props);
        } else if (method == OutputProperties.Method.HTML) {
            checkHtmlVersion(props.getHtmlVersion());
        }
    }

    private static void checkEncoding(String encoding) throws SAXException {
        boolean supported;
        try {
            supported = Charset.isSupported(encoding);
        } catch (IllegalCharsetNameException e) {
            supported = false;
        }
        if (!supported) {
            throw new SAXException("SESU0007: Unsupported output encoding: " + encoding);
        }
    }

    private static void checkNormalizationForm(String form) throws SAXException {
        if (form != null && !"none".equals(form) && !"NFC".equals(form) && !"NFD".equals(form)
                && !"NFKC".equals(form) && !"NFKD".equals(form)) {
            throw new SAXException("SESU0011: Unsupported normalization form: " + form);
        }
    }

    /** The XML output method, which XHTML follows. */
    private static void checkXml(OutputProperties props) throws SAXException {
        boolean xml10 = "1.0".equals(props.getVersion());
        if (props.isOmitXmlDeclaration()) {
            if (!"omit".equals(props.getStandalone())) {
                throw new SAXException("SEPM0009: standalone cannot be given "
                    + "when the XML declaration is omitted");
            }
            String systemId = props.getDoctypeSystem();
            if (!xml10 && systemId != null && !systemId.isEmpty()) {
                throw new SAXException("SEPM0009: the XML declaration cannot be omitted "
                    + "from a version " + props.getVersion() + " document with a DOCTYPE");
            }
        }
        if (xml10 && props.isUndeclarePrefixes()) {
            throw new SAXException("SEPM0010: undeclare-prefixes requires XML 1.1");
        }
    }

    private static void checkHtmlVersion(String version) throws SAXException {
        if (version == null) {
            return;
        }
        try {
            double number = Double.parseDouble(version.trim());
            for (int i = 0; i < HTML_VERSIONS.length; i++) {
                if (number == HTML_VERSIONS[i]) {
                    return;
                }
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        throw new SAXException("SESU0013: Unsupported HTML version: " + version);
    }

}
