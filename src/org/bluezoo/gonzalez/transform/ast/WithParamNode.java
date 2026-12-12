/*
 * WithParamNode.java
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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

import org.xml.sax.SAXException;

import org.bluezoo.gonzalez.transform.compiler.ExpressionHolder;
import org.bluezoo.gonzalez.transform.compiler.SequenceBuilderOutputHandler;
import org.bluezoo.gonzalez.transform.runtime.BufferOutputHandler;
import org.bluezoo.gonzalez.transform.runtime.OutputHandler;
import org.bluezoo.gonzalez.transform.runtime.SAXEventBuffer;
import org.bluezoo.gonzalez.transform.runtime.TransformContext;
import org.bluezoo.gonzalez.transform.xpath.XPathExpression;
import org.bluezoo.gonzalez.transform.xpath.expr.XPathException;
import org.bluezoo.gonzalez.transform.xpath.type.SequenceType;
import org.bluezoo.gonzalez.transform.xpath.type.XPathBoolean;
import org.bluezoo.gonzalez.transform.xpath.type.XPathDateTime;
import org.bluezoo.gonzalez.transform.xpath.type.XPathNumber;
import org.bluezoo.gonzalez.transform.xpath.type.XPathResultTreeFragment;
import org.bluezoo.gonzalez.transform.xpath.type.XPathSequence;
import org.bluezoo.gonzalez.transform.xpath.type.XPathString;
import org.bluezoo.gonzalez.transform.xpath.type.XPathValue;

/**
 * WithParamNode XSLT instruction.
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 */
public class WithParamNode extends XSLTInstruction implements ExpressionHolder {
    private final String namespaceURI;
    private final String localName;
    private final String expandedName; // Clark notation: {uri}localname or just localname
    private final XPathExpression selectExpr;
    private final SequenceNode content;
    private final boolean tunnel; // XSLT 2.0: whether this is a tunnel parameter
    private final String asType; // XSLT 2.0+: declared type

    /**
     * Creates a non-tunnel parameter with no declared type.
     *
     * @param namespaceURI the namespace URI of the parameter name, or null or empty if none
     * @param localName the local part of the parameter name
     * @param selectExpr the select expression, or null
     * @param content the sequence constructor, used if {@code selectExpr} is null; may be null
     */
    public WithParamNode(String namespaceURI, String localName, XPathExpression selectExpr, SequenceNode content) {
        this(namespaceURI, localName, selectExpr, content, false, null);
    }

    /**
     * Creates a parameter with no declared type.
     *
     * @param namespaceURI the namespace URI of the parameter name, or null or empty if none
     * @param localName the local part of the parameter name
     * @param selectExpr the select expression, or null
     * @param content the sequence constructor, used if {@code selectExpr} is null; may be null
     * @param tunnel true for a tunnel parameter
     */
    public WithParamNode(String namespaceURI, String localName, XPathExpression selectExpr, SequenceNode content, boolean tunnel) {
        this(namespaceURI, localName, selectExpr, content, tunnel, null);
    }

    /**
     * Creates a parameter.
     *
     * @param namespaceURI the namespace URI of the parameter name, or null or empty if none
     * @param localName the local part of the parameter name
     * @param selectExpr the select expression, or null
     * @param content the sequence constructor, used if {@code selectExpr} is null; may be null
     * @param tunnel true for a tunnel parameter
     * @param asType the {@code as} attribute, or null
     */
    public WithParamNode(String namespaceURI, String localName, XPathExpression selectExpr, SequenceNode content, boolean tunnel, String asType) {
        this.namespaceURI = namespaceURI;
        this.localName = localName;
        this.expandedName = makeExpandedName(namespaceURI, localName);
        this.selectExpr = selectExpr;
        this.content = content;
        this.tunnel = tunnel;
        this.asType = asType;
    }
    private static String makeExpandedName(String namespaceURI, String localName) {
        if (namespaceURI == null || namespaceURI.isEmpty()) {
            return localName;
        }
        return "{" + namespaceURI + "}" + localName;
    }

    /**
     * Returns the namespace URI of the parameter name.
     *
     * @return the URI, possibly null or empty
     */
    public String getNamespaceURI() { return namespaceURI; }

    /**
     * Returns the local part of the parameter name.
     *
     * @return the local name
     */
    public String getLocalName() { return localName; }

    /**
     * Returns the expanded parameter name.
     *
     * @return {@code {uri}local}, or the local name if there is no namespace
     */
    public String getName() { return expandedName; }

    /**
     * Returns the select expression.
     *
     * @return the expression, or null
     */
    public XPathExpression getSelectExpr() { return selectExpr; }

    /**
     * Returns the sequence constructor.
     *
     * @return the content, or null
     */
    public SequenceNode getContent() { return content; }

    /**
     * Returns whether this is a tunnel parameter.
     *
     * @return true if tunnel="yes"
     */
    public boolean isTunnel() { return tunnel; }

    /**
     * Returns the declared type.
     *
     * @return the {@code as} attribute, or null
     */
    public String getAsType() { return asType; }
    @Override public String getInstructionName() { return "with-param"; }

    @Override
    public List<XPathExpression> getExpressions() {
        List<XPathExpression> exprs = new ArrayList<XPathExpression>();
        if (selectExpr != null) {
            exprs.add(selectExpr);
        }
        return exprs;
    }

    @Override public void execute(TransformContext context, 
                                  OutputHandler output) throws SAXException {
        // With-param nodes are handled by call-template/apply-templates
    }
    
    /**
     * Computes the value to pass for this parameter.
     *
     * With strict type checking, a value declared as exactly one atomic type is
     * converted to that type and checked against it.
     *
     * @param context the context of the calling instruction
     * @return the parameter value; if there is neither a select expression nor content,
     *         the empty sequence when a type is declared, otherwise the empty string
     * @throws XPathException if evaluation fails, or with XTTE0590 if the value cannot
     *         be converted to the declared type
     * @throws SAXException if executing the content fails
     */
    public XPathValue evaluate(
            TransformContext context) 
            throws XPathException, SAXException {
        XPathValue value;
        if (selectExpr != null) {
            value = selectExpr.evaluate(context);
        } else if (content != null) {
            if (requiresSequenceConstruction()) {
                value = executeSequenceConstructor(context);
                if (value instanceof XPathSequence) {
                    XPathSequence seq = (XPathSequence) value;
                    if (seq.size() == 1) {
                        value = seq.iterator().next();
                    }
                }
            } else {
                SAXEventBuffer buffer = new SAXEventBuffer();
                content.execute(context, new BufferOutputHandler(buffer));
                value = new XPathResultTreeFragment(buffer);
            }
        } else if (asType != null) {
            value = XPathSequence.EMPTY;
        } else {
            value = XPathString.of("");
        }
        
        // Apply type coercion and validation for 'as' attribute (XSLT 2.0+)
        if (asType != null && value != null && context.isStrictTypeChecking()) {
            try {
                // Parse the expected type to check if we can handle it
                SequenceType expectedType = SequenceType.parse(asType, null);
                
                // Only attempt coercion and validation for atomic single-value types
                // Skip node types and sequences for now (require more complex handling)
                if (expectedType != null && expectedType.getItemKind() == SequenceType.ItemKind.ATOMIC &&
                    expectedType.getOccurrence() == SequenceType.Occurrence.ONE) {
                    
                    // Try to coerce the value to the target type
                    value = coerceParameterValue(value, asType);
                    
                    // Then validate that it matches
                    if (!expectedType.matches(value)) {
                        throw new XPathException("XTTE0590: Parameter value does not match declared type '" + 
                            asType + "'. Got: " + (value != null ? value.getType() : "null"));
                    }
                }
            } catch (XPathException e) {
                // Re-wrap with context about parameter
                throw new XPathException("XTTE0590: " + e.getMessage());
            }
        }
        
        return value;
    }
    
    /**
     * Coerces a parameter value to match the declared type.
     * Similar to function return type coercion.
     */
    private XPathValue coerceParameterValue(XPathValue value, String targetType) throws XPathException {
        if (value == null || targetType == null) {
            return value;
        }
        
        // Parse the target type
        SequenceType expectedType = SequenceType.parse(targetType, null);
        if (expectedType == null) {
            return value;
        }
        
        // If value already matches the type, return as-is to preserve type metadata
        if (expectedType.matches(value)) {
            return value;
        }
        
        // If it's an atomic type, try string-to-atomic conversion
        if (expectedType.getItemKind() == SequenceType.ItemKind.ATOMIC) {
            String typeLocalName = expectedType.getLocalName();
            String typeNsUri = expectedType.getNamespaceURI();
            
            if (typeNsUri != null && typeNsUri.equals(SequenceType.XS_NAMESPACE)) {
                String stringValue = value.asString();
                try {
                    switch (typeLocalName) {
                        case "double":
                            return new XPathNumber(Double.parseDouble(stringValue), false, true);
                        case "float":
                            return new XPathNumber(Float.parseFloat(stringValue), true);
                        case "decimal":
                            return new XPathNumber(new BigDecimal(stringValue));
                        case "integer":
                        case "int":
                        case "long":
                        case "short":
                            try {
                                return XPathNumber.ofInteger(Long.parseLong(stringValue));
                            } catch (NumberFormatException nfe) {
                                return XPathNumber.ofInteger(new BigInteger(stringValue));
                            }
                        case "boolean":
                            return XPathBoolean.of("true".equals(stringValue) || "1".equals(stringValue));
                        case "string":
                            return new XPathString(stringValue);
                        case "date":
                            return XPathDateTime.parseDate(stringValue);
                        case "dateTime":
                            return XPathDateTime.parseDateTime(stringValue);
                        case "time":
                            return XPathDateTime.parseTime(stringValue);
                        case "duration":
                        case "dayTimeDuration":
                        case "yearMonthDuration":
                            return XPathDateTime.parseDuration(stringValue);
                        default:
                            return value;
                    }
                } catch (NumberFormatException e) {
                    return value;
                } catch (XPathException e) {
                    return value;
                }
            }
        }
        
        return value;
    }

    /**
     * Checks if the declared type requires sequence construction mode
     * instead of result tree fragment mode. Types like map(*), array(*),
     * function(*), item(), and sequence types need their values preserved
     * rather than serialized as SAX events.
     */
    private boolean requiresSequenceConstruction() {
        if (asType == null) {
            return false;
        }
        String type = asType.trim();
        if (type.startsWith("map(") || type.startsWith("array(")
                || type.startsWith("function(")) {
            return true;
        }
        if (type.equals("item()") || type.startsWith("item()")) {
            return true;
        }
        return false;
    }

    private XPathValue executeSequenceConstructor(TransformContext context)
            throws SAXException {
        SequenceBuilderOutputHandler seqBuilder =
            new SequenceBuilderOutputHandler();
        if (content.getChildren() != null) {
            for (XSLTNode child : content.getChildren()) {
                child.execute(context, seqBuilder);
                seqBuilder.markItemBoundary();
            }
        }
        return seqBuilder.getSequence();
    }
}
