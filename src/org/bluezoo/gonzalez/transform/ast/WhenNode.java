/*
 * WhenNode.java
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
 * WhenNode XSLT instruction.
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 */
public class WhenNode extends XSLTInstruction implements ExpressionHolder {
    private final XPathExpression testExpr;
    private final SequenceNode content;
    /**
     * Creates a when branch.
     *
     * @param testExpr the test expression
     * @param content the content of the branch
     */
    public WhenNode(XPathExpression testExpr, SequenceNode content) {
        this.testExpr = testExpr;
        this.content = content;
    }
    /**
     * Returns the test expression.
     *
     * @return the expression
     */
    public XPathExpression getTestExpr() { return testExpr; }
    /**
     * Returns the content of the branch.
     *
     * @return the content
     */
    public SequenceNode getContent() { return content; }
    @Override public String getInstructionName() { return "when"; }

    @Override
    public List<XPathExpression> getExpressions() {
        List<XPathExpression> exprs = new ArrayList<XPathExpression>();
        if (testExpr != null) {
            exprs.add(testExpr);
        }
        return exprs;
    }

    @Override public void execute(TransformContext context, 
                                  OutputHandler output) throws SAXException {
        // When nodes are executed by ChooseNode
    }
}
