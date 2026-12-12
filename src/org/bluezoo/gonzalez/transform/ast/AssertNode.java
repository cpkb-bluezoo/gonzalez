/*
 * AssertNode.java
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
import org.bluezoo.gonzalez.transform.xpath.expr.XPathException;
import org.bluezoo.gonzalez.transform.xpath.type.XPathValue;

/**
 * AssertNode XSLT instruction.
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 */
public class AssertNode extends XSLTInstruction implements ExpressionHolder {
    private final XPathExpression testExpr;
    private final String errorCode;
    private final XSLTNode messageContent;
    
    /**
     * Creates an xsl:assert instruction.
     *
     * @param testExpr the expression that must be true
     * @param errorCode the error code to report on failure, or null for XTMM9001
     * @param messageContent the content of xsl:assert, or null; execution does not
     *        currently evaluate it
     */
    public AssertNode(XPathExpression testExpr, String errorCode, XSLTNode messageContent) {
        this.testExpr = testExpr;
        this.errorCode = errorCode;
        this.messageContent = messageContent;
    }
    
    @Override public String getInstructionName() { return "assert"; }

    @Override
    public List<XPathExpression> getExpressions() {
        List<XPathExpression> exprs = new ArrayList<XPathExpression>();
        if (testExpr != null) {
            exprs.add(testExpr);
        }
        return exprs;
    }

    @Override
    public void execute(TransformContext context, OutputHandler output) throws SAXException {
        if (!context.getStylesheet().isAssertionsEnabled()) {
            return;
        }
        try {
            XPathValue result = testExpr.evaluate(context);
            if (!result.asBoolean()) {
                String code = errorCode != null ? errorCode : "XTMM9001";
                throw new SAXException(code + ": Assertion failed");
            }
        } catch (XPathException e) {
            throw new SAXException("Error evaluating xsl:assert: " + e.getMessage(), e);
        }
    }
}
