/*
 * ParamNode.java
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

import java.util.ArrayList;
import java.util.List;

import org.xml.sax.SAXException;

import org.bluezoo.gonzalez.transform.compiler.ExpressionHolder;
import org.bluezoo.gonzalez.transform.runtime.OutputHandler;
import org.bluezoo.gonzalez.transform.runtime.TransformContext;
import org.bluezoo.gonzalez.transform.xpath.XPathExpression;

/**
 * ParamNode XSLT instruction.
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 */
public class ParamNode extends XSLTInstruction implements ExpressionHolder {
    private final String namespaceURI;
    private final String localName;
    private final XPathExpression selectExpr;
    private final SequenceNode content;
    private final String asType; // XSLT 2.0 type annotation
    private final boolean tunnel; // XSLT 2.0 tunnel parameter
    private final boolean required; // XSLT 2.0 required parameter
    private final boolean requiredAttrPresent;
    
    /**
     * Creates an untyped, optional, non-tunnel parameter.
     *
     * @param namespaceURI the parameter namespace URI, or null
     * @param localName the parameter local name
     * @param selectExpr the select expression, or null
     * @param content the sequence constructor giving the default, or null
     */
    public ParamNode(String namespaceURI, String localName, XPathExpression selectExpr, SequenceNode content) {
        this(namespaceURI, localName, selectExpr, content, null, false, false, false);
    }
    
    /**
     * Creates an optional, non-tunnel parameter.
     *
     * @param namespaceURI the parameter namespace URI, or null
     * @param localName the parameter local name
     * @param selectExpr the select expression, or null
     * @param content the sequence constructor giving the default, or null
     * @param asType the declared type from the {@code as} attribute, or null
     */
    public ParamNode(String namespaceURI, String localName, XPathExpression selectExpr, 
              SequenceNode content, String asType) {
        this(namespaceURI, localName, selectExpr, content, asType, false, false, false);
    }
    
    /**
     * Creates an optional parameter.
     *
     * @param namespaceURI the parameter namespace URI, or null
     * @param localName the parameter local name
     * @param selectExpr the select expression, or null
     * @param content the sequence constructor giving the default, or null
     * @param asType the declared type from the {@code as} attribute, or null
     * @param tunnel true for a tunnel parameter
     */
    public ParamNode(String namespaceURI, String localName, XPathExpression selectExpr, 
              SequenceNode content, String asType, boolean tunnel) {
        this(namespaceURI, localName, selectExpr, content, asType, tunnel, false, false);
    }
    
    /**
     * Creates a parameter.
     *
     * @param namespaceURI the parameter namespace URI, or null
     * @param localName the parameter local name
     * @param selectExpr the select expression, or null
     * @param content the sequence constructor giving the default, or null
     * @param asType the declared type from the {@code as} attribute, or null
     * @param tunnel true for a tunnel parameter
     * @param required true if a value must be supplied
     */
    public ParamNode(String namespaceURI, String localName, XPathExpression selectExpr, 
              SequenceNode content, String asType, boolean tunnel, boolean required) {
        this(namespaceURI, localName, selectExpr, content, asType, tunnel, required, false);
    }
    
    /**
     * Creates a parameter, recording whether {@code required} was written.
     *
     * @param namespaceURI the parameter namespace URI, or null
     * @param localName the parameter local name
     * @param selectExpr the select expression, or null
     * @param content the sequence constructor giving the default, or null
     * @param asType the declared type from the {@code as} attribute, or null
     * @param tunnel true for a tunnel parameter
     * @param required true if a value must be supplied
     * @param requiredAttrPresent true if the {@code required} attribute was specified
     */
    public ParamNode(String namespaceURI, String localName, XPathExpression selectExpr, 
              SequenceNode content, String asType, boolean tunnel, boolean required,
              boolean requiredAttrPresent) {
        this.namespaceURI = namespaceURI;
        this.localName = localName;
        this.selectExpr = selectExpr;
        this.content = content;
        this.asType = asType;
        this.tunnel = tunnel;
        this.required = required;
        this.requiredAttrPresent = requiredAttrPresent;
    }
    
    /**
     * Returns the parameter namespace URI.
     *
     * @return the namespace URI, or null
     */
    public String getNamespaceURI() { return namespaceURI; }
    /**
     * Returns the parameter local name.
     *
     * @return the local name
     */
    public String getLocalName() { return localName; }
    /**
     * Returns the local name, as {@link #getLocalName()} does.
     *
     * @return the local name
     */
    public String getName() { return localName; }  // For compatibility
    /**
     * Returns the select expression.
     *
     * @return the expression, or null
     */
    public XPathExpression getSelectExpr() { return selectExpr; }
    /**
     * Returns the sequence constructor giving the default value.
     *
     * @return the content, or null
     */
    public SequenceNode getContent() { return content; }
    /**
     * Returns the declared type.
     *
     * @return the value of the {@code as} attribute, or null
     */
    public String getAs() { return asType; }
    /**
     * Tells whether this is a tunnel parameter.
     *
     * @return true for a tunnel parameter
     */
    public boolean isTunnel() { return tunnel; }
    /**
     * Tells whether a value must be supplied.
     *
     * @return true if the parameter is required
     */
    public boolean isRequired() { return required; }
    /**
     * Tells whether the {@code required} attribute was specified.
     *
     * @return true if it was written on the xsl:param
     */
    public boolean isRequiredAttrPresent() { return requiredAttrPresent; }
    
    @Override public String getInstructionName() { return "param"; }

    @Override
    public List<XPathExpression> getExpressions() {
        List<XPathExpression> exprs = new ArrayList<XPathExpression>();
        if (selectExpr != null) {
            exprs.add(selectExpr);
        }
        return exprs;
    }

    @Override
    public void execute(TransformContext context, 
                       OutputHandler output) throws SAXException {
        // Params are handled by template instantiation
    }
}
