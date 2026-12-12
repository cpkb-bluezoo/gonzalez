/*
 * Operator.java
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

package org.bluezoo.gonzalez.transform.xpath.expr;

import org.bluezoo.gonzalez.transform.xpath.XPathToken;

/**
 * XPath binary operators with their precedence levels.
 *
 * <p>Precedence levels (higher number = higher precedence), matching
 * the XPath 3.1 grammar production ordering:
 * <ol>
 *   <li>or (1)</li>
 *   <li>and (2)</li>
 *   <li>=, !=, eq, ne, is, &lt;&lt;, &gt;&gt; (3)</li>
 *   <li>&lt;, &gt;, &lt;=, &gt;=, lt, le, gt, ge, || (4)</li>
 *   <li>to (5)</li>
 *   <li>+, - (6)</li>
 *   <li>*, div, idiv, mod (7)</li>
 *   <li>|, union (8)</li>
 *   <li>intersect, except (9)</li>
 * </ol>
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 */
public enum Operator {

    // Logical operators (lowest precedence)
    /** Logical disjunction. */
    OR("or", 1),
    /** Logical conjunction. */
    AND("and", 2),

    // Equality operators
    /** General comparison: equal. */
    EQUALS("=", 3),
    /** General comparison: not equal. */
    NOT_EQUALS("!=", 3),

    // Relational operators
    /** General comparison: less than. */
    LESS_THAN("<", 4),
    /** General comparison: less than or equal. */
    LESS_THAN_OR_EQUAL("<=", 4),
    /** General comparison: greater than. */
    GREATER_THAN(">", 4),
    /** General comparison: greater than or equal. */
    GREATER_THAN_OR_EQUAL(">=", 4),

    // Additive operators
    /** Addition. */
    PLUS("+", 6),
    /** Subtraction. */
    MINUS("-", 6),

    // Multiplicative operators
    /** Multiplication. */
    MULTIPLY("*", 7),
    /** Division. */
    DIV("div", 7),
    /** Integer division (XPath 2.0). */
    IDIV("idiv", 7),  // XPath 2.0 integer division
    /** Remainder. */
    MOD("mod", 7),

    // Union operator
    /** Node-set union, written {@code |} or {@code union}. */
    UNION("|", 8),
    
    // XPath 2.0 range operator (between string-concat and additive)
    /** Integer range. */
    TO("to", 5),
    
    // XPath 2.0 value comparison operators (same precedence as general comparison)
    /** Value comparison: equal. */
    VALUE_EQUALS("eq", 3),
    /** Value comparison: not equal. */
    VALUE_NOT_EQUALS("ne", 3),
    /** Value comparison: less than. */
    VALUE_LESS_THAN("lt", 4),
    /** Value comparison: less than or equal. */
    VALUE_LESS_THAN_OR_EQUAL("le", 4),
    /** Value comparison: greater than. */
    VALUE_GREATER_THAN("gt", 4),
    /** Value comparison: greater than or equal. */
    VALUE_GREATER_THAN_OR_EQUAL("ge", 4),
    
    // XPath 2.0 node comparison operators (same precedence as value comparison)
    /** Node identity. */
    NODE_IS("is", 3),
    /** Left node is before the right one in document order. */
    NODE_PRECEDES("<<", 3),
    /** Left node is after the right one in document order. */
    NODE_FOLLOWS(">>", 3),
    
    // XPath 2.0 set operators (above union)
    /** Nodes present in both operands. */
    INTERSECT("intersect", 9),
    /** Nodes of the left operand that are not in the right one. */
    EXCEPT("except", 9),
    
    // XPath 2.0 type operators (in order of precedence)
    /** Tests whether a value matches a sequence type. */
    INSTANCE_OF("instance of", 10),
    /** Asserts the dynamic type of a value. */
    TREAT_AS("treat as", 11),
    /** Tests whether a cast would succeed. */
    CASTABLE_AS("castable as", 12),
    /** Converts a value to another atomic type. */
    CAST_AS("cast as", 13),
    
    // XPath 3.0 string concatenation (between comparison and range)
    /** String concatenation (XPath 3.0). */
    STRING_CONCAT("||", 4),
    
    // XPath 3.0 simple map operator (highest precedence)
    /** Simple map: evaluates the right operand for each left item. */
    SIMPLE_MAP("!", 14),
    
    // XPath 3.0 arrow operator (very high precedence, right-associative)
    /** Arrow application of a function to the left operand. */
    ARROW("=>", 15);

    private final String symbol;
    private final int precedence;

    Operator(String symbol, int precedence) {
        this.symbol = symbol;
        this.precedence = precedence;
    }

    /**
     * Returns the operator symbol.
     *
     * @return the symbol
     */
    public String getSymbol() {
        return symbol;
    }

    /**
     * Returns the operator precedence (higher = binds tighter).
     *
     * @return the precedence level
     */
    public int getPrecedence() {
        return precedence;
    }

    /**
     * Returns true if this is a comparison operator.
     *
     * @return true for =, !=, &lt;, &lt;=, &gt;, &gt;=
     */
    public boolean isComparison() {
        return this == EQUALS || this == NOT_EQUALS ||
               this == LESS_THAN || this == LESS_THAN_OR_EQUAL ||
               this == GREATER_THAN || this == GREATER_THAN_OR_EQUAL;
    }

    /**
     * Returns true if this is an arithmetic operator.
     *
     * @return true for +, -, *, div, idiv, mod
     */
    public boolean isArithmetic() {
        return this == PLUS || this == MINUS ||
               this == MULTIPLY || this == DIV || this == IDIV || this == MOD;
    }

    /**
     * Returns true if this is a logical operator.
     *
     * @return true for and, or
     */
    public boolean isLogical() {
        return this == AND || this == OR;
    }

    /**
     * Converts an XPath token to an operator.
     *
     * @param token the token
     * @return the operator, or null if not an operator token
     */
    public static Operator fromToken(XPathToken token) {
        switch (token) {
            case OR: return OR;
            case AND: return AND;
            case EQUALS: return EQUALS;
            case NOT_EQUALS: return NOT_EQUALS;
            case LESS_THAN: return LESS_THAN;
            case LESS_THAN_OR_EQUAL: return LESS_THAN_OR_EQUAL;
            case GREATER_THAN: return GREATER_THAN;
            case GREATER_THAN_OR_EQUAL: return GREATER_THAN_OR_EQUAL;
            case PLUS: return PLUS;
            case MINUS: return MINUS;
            case STAR: return MULTIPLY;
            case STAR_MULTIPLY: return MULTIPLY;
            case DIV: return DIV;
            case IDIV: return IDIV;
            case MOD: return MOD;
            case PIPE: return UNION;
            case UNION: return UNION;  // 'union' keyword (synonym for |)
            case TO: return TO;
            case EQ: return VALUE_EQUALS;
            case NE: return VALUE_NOT_EQUALS;
            case LT: return VALUE_LESS_THAN;
            case LE: return VALUE_LESS_THAN_OR_EQUAL;
            case GT: return VALUE_GREATER_THAN;
            case GE: return VALUE_GREATER_THAN_OR_EQUAL;
            // XPath 2.0 node comparison
            case IS: return NODE_IS;
            case PRECEDES: return NODE_PRECEDES;
            case FOLLOWS: return NODE_FOLLOWS;
            // XPath 2.0 set operators
            case INTERSECT: return INTERSECT;
            case EXCEPT: return EXCEPT;
            // XPath 3.0 operators
            case CONCAT: return STRING_CONCAT;
            case BANG: return SIMPLE_MAP;
            case ARROW: return ARROW;
            default: return null;
        }
    }
    
    /**
     * Returns true if this is an XPath 2.0 node comparison operator.
     *
     * @return true for is, &lt;&lt;, &gt;&gt;
     */
    public boolean isNodeComparison() {
        return this == NODE_IS || this == NODE_PRECEDES || this == NODE_FOLLOWS;
    }
    
    /**
     * Returns true if this is an XPath 2.0 set operator.
     *
     * @return true for {@code |} (union), intersect and except
     */
    public boolean isSetOperator() {
        return this == INTERSECT || this == EXCEPT || this == UNION;
    }

    @Override
    public String toString() {
        return symbol;
    }

}
