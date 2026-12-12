/*
 * SortSpec.java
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

import org.bluezoo.gonzalez.transform.runtime.TransformContext;
import org.bluezoo.gonzalez.transform.xpath.XPathExpression;
import org.bluezoo.gonzalez.transform.xpath.expr.XPathException;

/**
 * Sort specification for xsl:sort instructions.
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 */
public class SortSpec {
    private final XPathExpression selectExpr;
    private final Object contentBody;
    private final AttributeValueTemplate dataTypeAvt;
    private final AttributeValueTemplate orderAvt;
    private final AttributeValueTemplate caseOrderAvt;
    private final AttributeValueTemplate langAvt;
    private final AttributeValueTemplate collationAvt;
    private boolean hasStable;
    
    /**
     * Creates a sort specification whose key is given by a select expression.
     *
     * @param selectExpr the sort key expression
     * @param dataTypeAvt the {@code data-type} attribute, or null if absent
     * @param orderAvt the {@code order} attribute, or null if absent
     * @param caseOrderAvt the {@code case-order} attribute, or null if absent
     * @param langAvt the {@code lang} attribute, or null if absent
     * @param collationAvt the {@code collation} attribute, or null if absent
     */
    public SortSpec(XPathExpression selectExpr, AttributeValueTemplate dataTypeAvt, 
                   AttributeValueTemplate orderAvt, AttributeValueTemplate caseOrderAvt, 
                   AttributeValueTemplate langAvt, AttributeValueTemplate collationAvt) {
        this(selectExpr, null, dataTypeAvt, orderAvt, caseOrderAvt, langAvt, collationAvt);
    }
    
    /**
     * Creates a sort specification whose key is given by either a select expression
     * or a sequence constructor.
     *
     * @param selectExpr the sort key expression, or null if a body is used
     * @param contentBody the {@code XSLTNode} body of xsl:sort, or null if a select
     *        expression is used
     * @param dataTypeAvt the {@code data-type} attribute, or null if absent
     * @param orderAvt the {@code order} attribute, or null if absent
     * @param caseOrderAvt the {@code case-order} attribute, or null if absent
     * @param langAvt the {@code lang} attribute, or null if absent
     * @param collationAvt the {@code collation} attribute, or null if absent
     */
    public SortSpec(XPathExpression selectExpr, Object contentBody,
                   AttributeValueTemplate dataTypeAvt, AttributeValueTemplate orderAvt,
                   AttributeValueTemplate caseOrderAvt, AttributeValueTemplate langAvt,
                   AttributeValueTemplate collationAvt) {
        this.selectExpr = selectExpr;
        this.contentBody = contentBody;
        this.dataTypeAvt = dataTypeAvt;
        this.orderAvt = orderAvt;
        this.caseOrderAvt = caseOrderAvt;
        this.langAvt = langAvt;
        this.collationAvt = collationAvt;
    }
    
    /**
     * Returns the sort key expression.
     *
     * @return the select expression, or null if a body is used
     */
    public XPathExpression getSelectExpr() { return selectExpr; }
    
    /**
     * Returns the sequence constructor that computes the sort key.
     *
     * @return the {@code XSLTNode} body, or null if a select expression is used
     */
    public Object getContentBody() { return contentBody; }
    
    /**
     * Returns whether the {@code stable} attribute was written on this xsl:sort,
     * whatever its value.
     *
     * @return true if the attribute was present
     */
    public boolean hasStable() { return hasStable; }
    
    /**
     * Records whether the {@code stable} attribute was written on this xsl:sort.
     *
     * @param hasStable true if the attribute was present
     */
    public void setHasStable(boolean hasStable) { this.hasStable = hasStable; }
    
    /**
     * Evaluates the {@code data-type} AVT at runtime.
     *
     * @param context the context in which to evaluate the attribute
     * @return the data type, such as "text" or "number", or null if unspecified
     * @throws XPathException if the attribute value template cannot be evaluated
     */
    public String getDataType(TransformContext context) throws XPathException {
        if (dataTypeAvt == null) {
            return null;
        }
        String value = dataTypeAvt.evaluate(context);
        return value != null && !value.isEmpty() ? value : null;
    }
    
    /**
     * Evaluates the {@code order} AVT at runtime.
     *
     * @param context the context in which to evaluate the attribute
     * @return the order, such as "descending"; "ascending" if unspecified
     * @throws XPathException if the attribute value template cannot be evaluated
     */
    public String getOrder(TransformContext context) throws XPathException {
        if (orderAvt == null) {
            return "ascending";
        }
        String value = orderAvt.evaluate(context);
        return value != null && !value.isEmpty() ? value : "ascending";
    }
    
    /**
     * Evaluates the {@code case-order} AVT at runtime.
     *
     * @param context the context in which to evaluate the attribute
     * @return the case order, such as "upper-first" or "lower-first", or null if unspecified
     * @throws XPathException if the attribute value template cannot be evaluated
     */
    public String getCaseOrder(TransformContext context) throws XPathException {
        if (caseOrderAvt == null) {
            return null;
        }
        String value = caseOrderAvt.evaluate(context);
        return value != null && !value.isEmpty() ? value : null;
    }
    
    /**
     * Evaluates the {@code lang} AVT at runtime.
     *
     * @param context the context in which to evaluate the attribute
     * @return the language, or null if unspecified
     * @throws XPathException if the attribute value template cannot be evaluated
     */
    public String getLang(TransformContext context) throws XPathException {
        if (langAvt == null) {
            return null;
        }
        String value = langAvt.evaluate(context);
        return value != null && !value.isEmpty() ? value : null;
    }
    
    /**
     * Evaluates the {@code collation} AVT at runtime.
     *
     * @param context the context in which to evaluate the attribute
     * @return the collation URI, or null for the default
     * @throws XPathException if the attribute value template cannot be evaluated
     */
    public String getCollation(TransformContext context) throws XPathException {
        if (collationAvt == null) {
            return null;
        }
        String value = collationAvt.evaluate(context);
        return value != null && !value.isEmpty() ? value : null;
    }
}
