/*
 * GonzalezTemplates.java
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

import org.bluezoo.gonzalez.transform.compiler.CompiledStylesheet;
import org.bluezoo.gonzalez.transform.compiler.OutputProperties;

import javax.xml.transform.Templates;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerConfigurationException;
import java.util.Properties;

/**
 * JAXP Templates implementation for compiled Gonzalez stylesheets.
 *
 * <p>Templates represent a compiled stylesheet that can create multiple
 * Transformer instances for concurrent transformation.
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 */
public class GonzalezTemplates implements Templates {

    /** The compiled XSLT stylesheet. */
    private final CompiledStylesheet stylesheet;

    /** Allowed protocols for external DTD access. */
    private String accessExternalDTD = "";

    /**
     * Creates templates from a compiled stylesheet.
     *
     * @param stylesheet the compiled stylesheet
     */
    public GonzalezTemplates(CompiledStylesheet stylesheet) {
        this.stylesheet = stylesheet;
    }

    /**
     * Sets the allowed protocols for external DTD access.
     *
     * @param accessExternalDTD comma-separated list of protocols, "all", or ""
     */
    void setAccessExternalDTD(String accessExternalDTD) {
        this.accessExternalDTD = accessExternalDTD != null ? accessExternalDTD : "";
    }

    /**
     * Creates a new Transformer instance from these templates.
     *
     * <p>Each Transformer instance is thread-safe and can be used
     * concurrently with other instances created from the same Templates.
     *
     * @return a new Transformer instance
     * @throws TransformerConfigurationException if the transformer cannot be created
     */
    @Override
    public Transformer newTransformer() throws TransformerConfigurationException {
        GonzalezTransformer transformer = new GonzalezTransformer(stylesheet);
        transformer.setAccessExternalDTD(accessExternalDTD);
        return transformer;
    }

    /**
     * Gets the output properties from the compiled stylesheet.
     *
     * <p>These properties reflect the xsl:output settings in the stylesheet,
     * such as method, encoding, indent, etc.
     *
     * @return a Properties object containing the output properties
     */
    @Override
    public Properties getOutputProperties() {
        return outputPropertiesOf(stylesheet);
    }

    /**
     * The JAXP output properties that a stylesheet's xsl:output amounts to.
     *
     * @param stylesheet the stylesheet, or null for an identity transform
     * @return a new set of properties
     */
    static Properties outputPropertiesOf(CompiledStylesheet stylesheet) {
        Properties props = new Properties();
        
        if (stylesheet != null) {
            OutputProperties op = stylesheet.getOutputProperties();
            
            props.setProperty("method", op.getMethod().name().toLowerCase());
            props.setProperty("version", op.getVersion());
            props.setProperty("encoding", op.getEncoding());
            props.setProperty("omit-xml-declaration", op.isOmitXmlDeclaration() ? "yes" : "no");
            props.setProperty("indent", op.isIndent() ? "yes" : "no");
            
            if (op.getDoctypePublic() != null) {
                props.setProperty("doctype-public", op.getDoctypePublic());
            }
            if (op.getDoctypeSystem() != null) {
                props.setProperty("doctype-system", op.getDoctypeSystem());
            }
            if (!"omit".equals(op.getStandalone())) {
                props.setProperty("standalone", op.getStandalone());
            }
            if (!op.getCdataSectionElements().isEmpty()) {
                StringBuilder names = new StringBuilder();
                for (String name : op.getCdataSectionElements()) {
                    if (names.length() > 0) {
                        names.append(' ');
                    }
                    names.append(name);
                }
                props.setProperty("cdata-section-elements", names.toString());
            }
            if (op.getMediaType() != null) {
                props.setProperty("media-type", op.getMediaType());
            }
        }
        
        return props;
    }

    /**
     * Returns the compiled stylesheet.
     *
     * @return the stylesheet
     */
    public CompiledStylesheet getStylesheet() {
        return stylesheet;
    }

}
