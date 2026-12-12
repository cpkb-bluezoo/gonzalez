/*
 * NumberFunctions.java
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

package org.bluezoo.gonzalez.transform.xpath.function;

import org.bluezoo.gonzalez.transform.xpath.Collation;
import org.bluezoo.gonzalez.transform.xpath.XPathContext;
import org.bluezoo.gonzalez.transform.xpath.expr.XPathException;
import org.bluezoo.gonzalez.transform.xpath.type.SequenceType;
import org.bluezoo.gonzalez.transform.xpath.type.XPathDateTime;
import org.bluezoo.gonzalez.transform.xpath.type.XPathNode;
import org.bluezoo.gonzalez.transform.xpath.type.XPathNodeSet;
import org.bluezoo.gonzalez.transform.xpath.type.XPathNumber;
import org.bluezoo.gonzalez.transform.xpath.type.XPathSequence;
import org.bluezoo.gonzalez.transform.xpath.type.XPathString;
import org.bluezoo.gonzalez.transform.xpath.type.XPathUntypedAtomic;
import org.bluezoo.gonzalez.transform.xpath.type.XPathValue;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.bluezoo.gonzalez.transform.xpath.function.TypeAnnotatedFunction.typed;

/**
 * XPath 1.0 number functions.
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 */
public final class NumberFunctions {

    private NumberFunctions() {}

    /**
     * XPath 1.0 number() function.
     * 
     * <p>Converts the argument (or context node if no argument) to a number.
     * 
     * <p>Signature: number(object?) \u2192 number
     * 
     * @see <a href="https://www.w3.org/TR/xpath/#function-number">XPath 1.0 number()</a>
     */
    public static final Function NUMBER = new Function() {
        @Override public String getName() { return "number"; }
        @Override public int getMinArgs() { return 0; }
        @Override public int getMaxArgs() { return 1; }

        @Override
        public XPathValue evaluate(List<XPathValue> args, XPathContext context)
                throws XPathException {
            boolean isXPath2 = context.getXsltVersion() >= 2.0;
            if (args.isEmpty()) {
                // XPath 2.0+: context item may be an atomic value (e.g. in simple map)
                XPathValue contextItem = context.getContextItem();
                if (contextItem != null && !contextItem.isNodeSet()
                        && !(contextItem instanceof XPathNode)) {
                    double num = contextItem.asNumber();
                    if (isXPath2) {
                        return XPathNumber.ofExplicitDouble(num);
                    }
                    return XPathNumber.of(num);
                }
                String str = context.getContextNode().getStringValue();
                try {
                    double num = Double.parseDouble(str.trim());
                    if (isXPath2) {
                        return XPathNumber.ofExplicitDouble(num);
                    }
                    return XPathNumber.of(num);
                } catch (NumberFormatException e) {
                    return XPathNumber.NaN;
                }
            }
            XPathValue arg = args.get(0);
            if (StringFunctions.isFunctionItem(arg)) {
                throw new XPathException("FOTY0013: Cannot atomize a function item");
            }
            double num = arg.asNumber();
            if (isXPath2) {
                return XPathNumber.ofExplicitDouble(num);
            }
            return XPathNumber.of(num);
        }
    };

    /**
     * XPath 1.0/2.0 sum() function.
     * 
     * <p>Returns the sum of numeric values.
     * 
     * <p>XPath 1.0 signature: sum(node-set) \u2192 number
     * <p>XPath 2.0 signature: sum($arg as xs:anyAtomicType*) \u2192 xs:anyAtomicType
     * <p>XPath 2.0 signature: sum($arg as xs:anyAtomicType*, $zero as xs:anyAtomicType?) \u2192 xs:anyAtomicType?
     * 
     * @see <a href="https://www.w3.org/TR/xpath/#function-sum">XPath 1.0 sum()</a>
     * @see <a href="https://www.w3.org/TR/xpath-functions/#func-sum">XPath 2.0 sum()</a>
     */
    public static final Function SUM = new Function() {
        @Override public String getName() { return "sum"; }
        @Override public int getMinArgs() { return 1; }
        @Override public int getMaxArgs() { return 2; }

        @Override
        public XPathValue evaluate(List<XPathValue> args, XPathContext context) throws XPathException {
            XPathValue arg = args.get(0);
            
            // XPath 2.0: second argument is the zero value (default 0)
            XPathValue zeroArg = args.size() > 1 ? args.get(1) : null;
            
            // Handle node-set (XPath 1.0 style)
            if (arg.isNodeSet()) {
                XPathNodeSet nodeSet = arg.asNodeSet();
                if (nodeSet.isEmpty()) {
                    if (zeroArg != null) {
                        return zeroArg;
                    }
                    return XPathNumber.of(0);
                }
                double sum = 0;
                for (XPathNode node : nodeSet) {
                    String str = node.getStringValue().trim();
                    try {
                        sum += Double.parseDouble(str);
                    } catch (NumberFormatException e) {
                        return XPathNumber.NaN;
                    }
                }
                return XPathNumber.of(sum);
            }
            
            // Handle sequence (XPath 2.0 style)
            if (arg.isSequence()) {
                java.util.Iterator<XPathValue> iter = arg.sequenceIterator();
                if (!iter.hasNext()) {
                    if (zeroArg != null) {
                        return zeroArg;
                    }
                    return XPathNumber.of(0);
                }
                
                // Collect and atomize all items
                List<XPathValue> rawItems = new ArrayList<XPathValue>();
                while (iter.hasNext()) {
                    XPathValue item = iter.next();
                    rawItems.add(atomizeForSum(item));
                }
                
                // Peek at first item to detect duration sequences
                XPathValue first = rawItems.get(0);
                if (first instanceof XPathDateTime && ((XPathDateTime) first).isDuration()) {
                    XPathDateTime durationSum = (XPathDateTime) first;
                    for (int i = 1; i < rawItems.size(); i++) {
                        XPathValue item = rawItems.get(i);
                        if (item instanceof XPathDateTime && ((XPathDateTime) item).isDuration()) {
                            durationSum = durationSum.add((XPathDateTime) item);
                        } else {
                            throw new XPathException("FORG0006: Mixed types in sum()");
                        }
                    }
                    return durationSum;
                }
                
                // Numeric sum - check first item type compatibility
                if (first instanceof XPathString && !(first instanceof XPathUntypedAtomic)) {
                    throw new XPathException("FORG0006: Cannot use string value in sum()");
                }
                
                // Collect remaining items to determine result type
                List<XPathValue> items = new ArrayList<XPathValue>();
                items.add(first);
                for (int i = 1; i < rawItems.size(); i++) {
                    XPathValue item = rawItems.get(i);
                    if (item instanceof XPathString && !(item instanceof XPathUntypedAtomic)) {
                        throw new XPathException("FORG0006: Cannot use string value in sum()");
                    }
                    if (item instanceof XPathDateTime && ((XPathDateTime) item).isDuration()) {
                        throw new XPathException("FORG0006: Mixed types in sum(): " +
                            "cannot add duration to numeric value");
                    }
                    items.add(item);
                }
                
                // Use BigDecimal when all items are decimal or integer
                boolean allExact = true;
                boolean hasDecimal = false;
                for (int i = 0; i < items.size(); i++) {
                    XPathValue item = items.get(i);
                    if (item instanceof XPathNumber) {
                        XPathNumber xn = (XPathNumber) item;
                        if (xn.isDecimal()) {
                            hasDecimal = true;
                        } else if (!xn.isExactInteger()
                                || xn.isFloat() || xn.isExplicitDouble()) {
                            allExact = false;
                            break;
                        }
                    } else {
                        allExact = false;
                        break;
                    }
                }
                
                if (allExact && !hasDecimal) {
                    // All integers: return exact integer sum
                    BigInteger intSum = BigInteger.ZERO;
                    for (int i = 0; i < items.size(); i++) {
                        XPathNumber xn = (XPathNumber) items.get(i);
                        BigInteger bi = xn.toBigInteger();
                        if (bi != null) {
                            intSum = intSum.add(bi);
                        } else {
                            intSum = intSum.add(
                                BigInteger.valueOf((long) xn.asNumber()));
                        }
                    }
                    return XPathNumber.ofInteger(intSum);
                }
                
                if (allExact && hasDecimal) {
                    BigDecimal decSum = BigDecimal.ZERO;
                    for (int i = 0; i < items.size(); i++) {
                        XPathNumber xn = (XPathNumber) items.get(i);
                        BigDecimal bd = xn.getDecimalValue();
                        if (bd != null) {
                            decSum = decSum.add(bd);
                        } else {
                            BigInteger bi = xn.toBigInteger();
                            if (bi != null) {
                                decSum = decSum.add(new BigDecimal(bi));
                            } else {
                                decSum = decSum.add(
                                    BigDecimal.valueOf(xn.asNumber()));
                            }
                        }
                    }
                    return new XPathNumber(decSum);
                }
                
                // Determine result type from operands
                boolean allFloat = true;
                boolean hasExplicitDouble = false;
                for (int i = 0; i < items.size(); i++) {
                    XPathValue item = items.get(i);
                    if (item instanceof XPathNumber) {
                        XPathNumber xn = (XPathNumber) item;
                        if (xn.isExplicitDouble()) {
                            hasExplicitDouble = true;
                            allFloat = false;
                        } else if (!xn.isFloat()) {
                            allFloat = false;
                        }
                    } else {
                        allFloat = false;
                    }
                }

                double sum = first.asNumber();
                if (Double.isNaN(sum)) {
                    return XPathNumber.NaN;
                }
                for (int i = 1; i < items.size(); i++) {
                    double num = items.get(i).asNumber();
                    if (Double.isNaN(num)) {
                        return XPathNumber.NaN;
                    }
                    sum += num;
                }
                if (allFloat) {
                    return new XPathNumber(sum, true);
                }
                if (hasExplicitDouble) {
                    return XPathNumber.ofExplicitDouble(sum);
                }
                return XPathNumber.of(sum);
            }
            
            // Single value
            return XPathNumber.of(arg.asNumber());
        }

        private XPathValue atomizeForSum(XPathValue item) throws XPathException {
            String sv = null;
            if (item instanceof XPathNode) {
                sv = ((XPathNode) item).getStringValue();
            } else if (item.isNodeSet()) {
                XPathNodeSet ns = item.asNodeSet();
                if (ns != null && !ns.isEmpty()) {
                    sv = ns.iterator().next().getStringValue();
                }
            }
            if (sv != null) {
                String trimmed = sv.trim();
                try {
                    double d = Double.parseDouble(trimmed);
                    return XPathNumber.of(d);
                } catch (NumberFormatException e) {
                    throw new XPathException("FORG0001: Cannot cast '" + trimmed +
                        "' to xs:double");
                }
            }
            return item;
        }
    };

    /**
     * XPath 1.0 floor() function.
     * 
     * <p>Returns the largest integer not greater than the argument.
     * 
     * <p>Signature: floor(number) \u2192 number
     * 
     * @see <a href="https://www.w3.org/TR/xpath/#function-floor">XPath 1.0 floor()</a>
     */
    public static final Function FLOOR = new Function() {
        @Override public String getName() { return "floor"; }
        @Override public int getMinArgs() { return 1; }
        @Override public int getMaxArgs() { return 1; }
        @Override public ArgType[] getArgumentTypes() { return new ArgType[] { ArgType.NUMERIC }; }

        @Override
        public XPathValue evaluate(List<XPathValue> args, XPathContext context) {
            XPathValue arg = args.get(0);
            double value = arg.asNumber();
            double result = Math.floor(value);
            if (arg instanceof XPathNumber) {
                XPathNumber xn = (XPathNumber) arg;
                if (xn.isFloat()) {
                    return new XPathNumber(result, true);
                }
                if (xn.isExplicitDouble()) {
                    return XPathNumber.ofExplicitDouble(result);
                }
            }
            return XPathNumber.of(result);
        }
    };

    /**
     * XPath 1.0 ceiling() function.
     * 
     * <p>Returns the smallest integer not less than the argument.
     * 
     * <p>Signature: ceiling(number) \u2192 number
     * 
     * @see <a href="https://www.w3.org/TR/xpath/#function-ceiling">XPath 1.0 ceiling()</a>
     */
    public static final Function CEILING = new Function() {
        @Override public String getName() { return "ceiling"; }
        @Override public int getMinArgs() { return 1; }
        @Override public int getMaxArgs() { return 1; }
        @Override public ArgType[] getArgumentTypes() { return new ArgType[] { ArgType.NUMERIC }; }

        @Override
        public XPathValue evaluate(List<XPathValue> args, XPathContext context) {
            XPathValue arg = args.get(0);
            double value = arg.asNumber();
            double result = Math.ceil(value);
            if (arg instanceof XPathNumber) {
                XPathNumber xn = (XPathNumber) arg;
                if (xn.isFloat()) {
                    return new XPathNumber(result, true);
                }
                if (xn.isExplicitDouble()) {
                    return XPathNumber.ofExplicitDouble(result);
                }
            }
            return XPathNumber.of(result);
        }
    };

    /**
     * XPath 1.0 round() function.
     * 
     * <p>Rounds the argument to the nearest integer. Uses round-half-to-positive-infinity
     * semantics (e.g., -0.5 rounds to -0.0, not -1).
     * 
     * <p>Signature: round(number) \u2192 number
     * 
     * @see <a href="https://www.w3.org/TR/xpath/#function-round">XPath 1.0 round()</a>
     */
    public static final Function ROUND = new Function() {
        @Override public String getName() { return "round"; }
        @Override public int getMinArgs() { return 1; }
        @Override public int getMaxArgs() { return 2; }
        @Override public ArgType[] getArgumentTypes() { return new ArgType[] { ArgType.NUMERIC, ArgType.NUMERIC }; }

        @Override
        public XPathValue evaluate(List<XPathValue> args, XPathContext context) {
            XPathValue arg = args.get(0);
            double value = arg.asNumber();

            if (Double.isNaN(value) || Double.isInfinite(value)) {
                if (arg instanceof XPathNumber) {
                    XPathNumber xn = (XPathNumber) arg;
                    if (xn.isFloat()) {
                        return new XPathNumber(value, true);
                    }
                    if (xn.isExplicitDouble()) {
                        return XPathNumber.ofExplicitDouble(value);
                    }
                }
                return XPathNumber.of(value);
            }

            boolean negativeZero =
                (Double.doubleToRawLongBits(value) == Long.MIN_VALUE);
            if (negativeZero) {
                if (arg instanceof XPathNumber && ((XPathNumber) arg).isFloat()) {
                    return new XPathNumber(-0.0, true);
                }
                return XPathNumber.of(-0.0);
            }

            // XPath 3.0: round($value, $precision) - round to N decimal places
            if (args.size() >= 2) {
                int precision = (int) args.get(1).asNumber();
                if (arg instanceof XPathNumber) {
                    XPathNumber xn = (XPathNumber) arg;
                    if (xn.isFloat()) {
                        // Float: preserve float type, use half-toward-positive-infinity
                        float fval = (float) value;
                        double factor = Math.pow(10.0, precision);
                        float rounded = (float) (Math.floor(fval * factor + 0.5) / factor);
                        return new XPathNumber(rounded, true);
                    }
                    if (xn.isExplicitDouble()) {
                        // Double: use BigDecimal for exact rounding, return as explicit double
                        // half-toward-positive-infinity: floor(x * 10^n + 0.5) / 10^n
                        BigDecimal bd = new BigDecimal(value);
                        java.math.RoundingMode rm = value >= 0
                            ? java.math.RoundingMode.HALF_UP : java.math.RoundingMode.HALF_DOWN;
                        bd = bd.setScale(precision, rm);
                        return XPathNumber.ofExplicitDouble(bd.doubleValue());
                    }
                    if (xn.isDecimal()) {
                        // Decimal: use BigDecimal arithmetic with half-toward-positive-infinity
                        BigDecimal bd = xn.getDecimalValue();
                        java.math.RoundingMode rm = bd.signum() >= 0
                            ? java.math.RoundingMode.HALF_UP : java.math.RoundingMode.HALF_DOWN;
                        bd = bd.setScale(precision, rm);
                        bd = bd.stripTrailingZeros();
                        return new XPathNumber(bd);
                    }
                    if (xn.isExactInteger()) {
                        java.math.BigInteger bi = xn.toBigInteger();
                        BigDecimal bd = new BigDecimal(bi);
                        java.math.RoundingMode rm = bi.signum() >= 0
                            ? java.math.RoundingMode.HALF_UP : java.math.RoundingMode.HALF_DOWN;
                        bd = bd.setScale(precision, rm);
                        if (bd.scale() <= 0) {
                            return XPathNumber.ofInteger(bd.toBigInteger());
                        }
                        return new XPathNumber(bd.stripTrailingZeros());
                    }
                }
                // Default: use BigDecimal for precision-preserving rounding
                java.math.RoundingMode rm = value >= 0
                    ? java.math.RoundingMode.HALF_UP : java.math.RoundingMode.HALF_DOWN;
                BigDecimal bd = BigDecimal.valueOf(value);
                bd = bd.setScale(precision, rm);
                bd = bd.stripTrailingZeros();
                if (bd.scale() <= 0) {
                    return XPathNumber.of(bd.doubleValue());
                }
                return new XPathNumber(bd);
            }

            // Exact integers are already rounded
            if (arg instanceof XPathNumber && ((XPathNumber) arg).isExactInteger()) {
                return arg;
            }

            // XPath 1.0: round-half-to-positive-infinity
            if (value < 0 && value > -0.5) {
                if (arg instanceof XPathNumber && ((XPathNumber) arg).isFloat()) {
                    return new XPathNumber(-0.0, true);
                }
                return XPathNumber.of(-0.0);
            }

            double result = Math.floor(value + 0.5);
            if (arg instanceof XPathNumber) {
                XPathNumber xn = (XPathNumber) arg;
                if (xn.isFloat()) {
                    return new XPathNumber(result, true);
                }
                if (xn.isExplicitDouble()) {
                    return XPathNumber.ofExplicitDouble(result);
                }
            }
            return XPathNumber.of(result);
        }
    };

    // ========== XPath 2.0/3.0 Number Functions ==========
    
    /**
     * XPath 2.0 abs() function.
     * 
     * <p>Returns the absolute value of a number.
     * 
     * <p>Signature: abs(numeric?) \u2192 numeric?
     * 
     * @see <a href="https://www.w3.org/TR/xpath20/#function-abs">XPath 2.0 abs()</a>
     */
    public static final Function ABS = new Function() {
        @Override public String getName() { return "abs"; }
        @Override public int getMinArgs() { return 1; }
        @Override public int getMaxArgs() { return 1; }
        @Override public ArgType[] getArgumentTypes() { return new ArgType[] { ArgType.NUMERIC }; }

        @Override
        public XPathValue evaluate(List<XPathValue> args, XPathContext context) throws XPathException {
            XPathValue arg = args.get(0);
            if (arg == null || (arg instanceof XPathSequence && ((XPathSequence)arg).isEmpty())) {
                return XPathSequence.EMPTY;
            }
            double value = arg.asNumber();
            return XPathNumber.of(Math.abs(value));
        }
    };
    
    /**
     * XPath 2.0 round-half-to-even() function.
     * 
     * <p>Rounds a number to the nearest value with the specified precision, using
     * round-half-to-even (banker's rounding) semantics.
     * 
     * <p>Signature: round-half-to-even(numeric?, integer?) \u2192 numeric?
     * 
     * @see <a href="https://www.w3.org/TR/xpath20/#function-round-half-to-even">XPath 2.0 round-half-to-even()</a>
     */
    public static final Function ROUND_HALF_TO_EVEN = new Function() {
        @Override public String getName() { return "round-half-to-even"; }
        @Override public int getMinArgs() { return 1; }
        @Override public int getMaxArgs() { return 2; }
        @Override public ArgType[] getArgumentTypes() { return new ArgType[] { ArgType.NUMERIC, ArgType.NUMERIC }; }

        @Override
        public XPathValue evaluate(List<XPathValue> args, XPathContext context) throws XPathException {
            XPathValue arg = args.get(0);
            if (arg == null || (arg instanceof XPathSequence && ((XPathSequence)arg).isEmpty())) {
                return XPathSequence.EMPTY;
            }
            
            double value = arg.asNumber();
            if (Double.isNaN(value) || Double.isInfinite(value)) {
                return XPathNumber.of(value);
            }
            
            int precision = 0;
            if (args.size() > 1) {
                precision = (int) args.get(1).asNumber();
            }
            
            BigDecimal bd = BigDecimal.valueOf(value);
            bd = bd.setScale(precision, RoundingMode.HALF_EVEN);
            return XPathNumber.of(bd.doubleValue());
        }
    };
    
    /**
     * XPath 2.0 min() function.
     * 
     * <p>Returns the minimum value from a sequence of comparable items.
     * Supports both numeric comparison and string comparison with collation.
     * 
     * <p>Signature: min(item()*, collation?) \u2192 atomic?
     * 
     * @see <a href="https://www.w3.org/TR/xpath20/#function-min">XPath 2.0 min()</a>
     */
    public static final Function MIN = new Function() {
        @Override public String getName() { return "min"; }
        @Override public int getMinArgs() { return 1; }
        @Override public int getMaxArgs() { return 2; }  // Can have collation

        @Override
        public XPathValue evaluate(List<XPathValue> args, XPathContext context) throws XPathException {
            List<XPathValue> items = getValues(args.get(0));
            if (items.isEmpty()) {
                return XPathSequence.EMPTY;
            }
            
            // Check if all values are strings (for collation-based comparison)
            boolean allStrings = true;
            boolean allDateTimes = true;
            for (XPathValue v : items) {
                if (!(v instanceof XPathString)) {
                    allStrings = false;
                }
                if (!(v instanceof XPathDateTime)) {
                    allDateTimes = false;
                }
            }
            
            if (allStrings) {
                // Use collation for string comparison
                Collation collation;
                if (args.size() > 1) {
                    String collUri = args.get(1).asString();
                    collation = Collation.forUri(collUri);
                } else {
                    String defaultUri = context.getDefaultCollation();
                    collation = Collation.forUri(defaultUri != null ? defaultUri : Collation.CODEPOINT_URI);
                }
                
                XPathValue minValue = items.get(0);
                for (int i = 1; i < items.size(); i++) {
                    XPathValue current = items.get(i);
                    if (collation.compare(current.asString(), minValue.asString()) < 0) {
                        minValue = current;
                    }
                }
                return minValue;
            } else if (allDateTimes) {
                // Date/time/duration comparison using compareTo
                XPathDateTime minValue = (XPathDateTime) items.get(0);
                for (int i = 1; i < items.size(); i++) {
                    XPathDateTime current = (XPathDateTime) items.get(i);
                    if (current.compareTo(minValue) < 0) {
                        minValue = current;
                    }
                }
                return minValue;
            } else {
                // FORG0006: if neither allStrings nor allDateTimes, check for mixed types
                // xs:untypedAtomic is promotable to xs:double so it's allowed in numeric context
                for (XPathValue v : items) {
                    if ((v instanceof XPathString && !(v instanceof XPathUntypedAtomic))
                            || v instanceof XPathDateTime) {
                        throw new XPathException("FORG0006: Incompatible types in min() sequence");
                    }
                }
                // Numeric comparison
                double min = Double.POSITIVE_INFINITY;
                for (XPathValue item : items) {
                    double v = item.asNumber();
                    if (Double.isNaN(v)) {
                        return XPathNumber.NaN;
                    }
                    if (v < min) {
                        min = v;
                    }
                }
                return XPathNumber.of(min);
            }
        }
    };
    
    /**
     * XPath 2.0 max() function.
     * 
     * <p>Returns the maximum value from a sequence of comparable items.
     * Supports both numeric comparison and string comparison with collation.
     * 
     * <p>Signature: max(item()*, collation?) \u2192 atomic?
     * 
     * @see <a href="https://www.w3.org/TR/xpath20/#function-max">XPath 2.0 max()</a>
     */
    public static final Function MAX = new Function() {
        @Override public String getName() { return "max"; }
        @Override public int getMinArgs() { return 1; }
        @Override public int getMaxArgs() { return 2; }  // Can have collation

        @Override
        public XPathValue evaluate(List<XPathValue> args, XPathContext context) throws XPathException {
            List<XPathValue> items = getValues(args.get(0));
            if (items.isEmpty()) {
                return XPathSequence.EMPTY;
            }
            
            // Check if all values are strings (for collation-based comparison)
            boolean allStrings = true;
            boolean allDateTimes = true;
            for (XPathValue v : items) {
                if (!(v instanceof XPathString)) {
                    allStrings = false;
                }
                if (!(v instanceof XPathDateTime)) {
                    allDateTimes = false;
                }
            }
            
            if (allStrings) {
                // Use collation for string comparison
                Collation collation;
                if (args.size() > 1) {
                    String collUri = args.get(1).asString();
                    collation = Collation.forUri(collUri);
                } else {
                    String defaultUri = context.getDefaultCollation();
                    collation = Collation.forUri(defaultUri != null ? defaultUri : Collation.CODEPOINT_URI);
                }
                
                XPathValue maxValue = items.get(0);
                for (int i = 1; i < items.size(); i++) {
                    XPathValue current = items.get(i);
                    if (collation.compare(current.asString(), maxValue.asString()) > 0) {
                        maxValue = current;
                    }
                }
                return maxValue;
            } else if (allDateTimes) {
                // Date/time/duration comparison using compareTo
                XPathDateTime maxValue = (XPathDateTime) items.get(0);
                for (int i = 1; i < items.size(); i++) {
                    XPathDateTime current = (XPathDateTime) items.get(i);
                    if (current.compareTo(maxValue) > 0) {
                        maxValue = current;
                    }
                }
                return maxValue;
            } else {
                // FORG0006: if neither allStrings nor allDateTimes, check for mixed types
                // xs:untypedAtomic is promotable to xs:double so it's allowed in numeric context
                for (XPathValue v : items) {
                    if ((v instanceof XPathString && !(v instanceof XPathUntypedAtomic))
                            || v instanceof XPathDateTime) {
                        throw new XPathException("FORG0006: Incompatible types in max() sequence");
                    }
                }
                // Numeric comparison
                double max = Double.NEGATIVE_INFINITY;
                for (XPathValue item : items) {
                    double v = item.asNumber();
                    if (Double.isNaN(v)) {
                        return XPathNumber.NaN;
                    }
                    if (v > max) {
                        max = v;
                    }
                }
                return XPathNumber.of(max);
            }
        }
    };
    
    /**
     * XPath 2.0 avg() function.
     * 
     * <p>Returns the average (arithmetic mean) of a sequence of numeric values.
     * 
     * <p>Signature: avg(numeric*) \u2192 numeric?
     * 
     * @see <a href="https://www.w3.org/TR/xpath20/#function-avg">XPath 2.0 avg()</a>
     */
    public static final Function AVG = new Function() {
        @Override public String getName() { return "avg"; }
        @Override public int getMinArgs() { return 1; }
        @Override public int getMaxArgs() { return 1; }

        @Override
        public XPathValue evaluate(List<XPathValue> args, XPathContext context) throws XPathException {
            XPathValue arg = args.get(0);
            
            List<XPathValue> items = getValues(arg);
            
            if (items.isEmpty()) {
                return XPathSequence.EMPTY;
            }
            
            // Check if first item is a duration
            XPathValue first = items.get(0);
            if (first instanceof XPathDateTime && ((XPathDateTime) first).isDuration()) {
                XPathDateTime durationSum = (XPathDateTime) first;
                for (int i = 1; i < items.size(); i++) {
                    XPathValue item = items.get(i);
                    if (item instanceof XPathDateTime && ((XPathDateTime) item).isDuration()) {
                        durationSum = durationSum.add((XPathDateTime) item);
                    } else {
                        throw new XPathException("FORG0006: Mixed types in avg()");
                    }
                }
                return durationSum.divide(items.size());
            }
            
            // Numeric average - check for mixed types
            if (first instanceof XPathString && !(first instanceof XPathUntypedAtomic)) {
                throw new XPathException("FORG0006: Cannot use string value in avg()");
            }
            double sum = 0;
            for (int i = 0; i < items.size(); i++) {
                XPathValue item = items.get(i);
                if (item instanceof XPathDateTime && ((XPathDateTime) item).isDuration()) {
                    throw new XPathException("FORG0006: Mixed types in avg(): " +
                        "cannot mix numeric and duration values");
                }
                if (item instanceof XPathString && !(item instanceof XPathUntypedAtomic)) {
                    throw new XPathException("FORG0006: Cannot use string value in avg()");
                }
                double v = item.asNumber();
                if (Double.isNaN(v)) {
                    return XPathNumber.NaN;
                }
                sum += v;
            }
            return XPathNumber.of(sum / items.size());
        }
    };
    
    /**
     * XPath 2.0 format-integer() function.
     * 
     * <p>Formats an integer according to a picture string. Supports decimal, alphabetic,
     * Roman numeral, and word formats.
     * 
     * <p>Signature: format-integer(integer?, string, string?) \u2192 string
     * 
     * @see <a href="https://www.w3.org/TR/xpath-functions-30/#func-format-integer">XPath 3.0 format-integer()</a>
     */
    public static final Function FORMAT_INTEGER = new Function() {
        @Override public String getName() { return "format-integer"; }
        @Override public int getMinArgs() { return 2; }
        @Override public int getMaxArgs() { return 3; }

        @Override
        public XPathValue evaluate(List<XPathValue> args, XPathContext context) throws XPathException {
            XPathValue arg = args.get(0);
            if (arg == null || (arg instanceof XPathSequence && ((XPathSequence)arg).isEmpty())) {
                return XPathString.EMPTY;
            }
            
            long value = (long) arg.asNumber();
            String picture = args.get(1).asString();
            String language = args.size() > 2 ? args.get(2).asString() : "en";
            
            return XPathString.of(formatInteger(value, picture, language));
        }
        
        private String formatInteger(long value, String picture, String language) throws XPathException {
            if (picture.isEmpty()) {
                throw new XPathException("Empty picture string in format-integer");
            }
            
            // Parse picture string: [prefix]primary-format[suffix]
            // Primary formats: 1, 01, A, a, I, i, W, w, Ww, etc.
            String prefix = "";
            String suffix = "";
            String format = picture;
            
            // Simple implementation - handle common formats
            boolean negative = value < 0;
            long absValue = Math.abs(value);
            String result;
            
            if (format.equals("1") || format.matches("0+1?")) {
                // Decimal with optional leading zeros
                int minWidth = format.length();
                result = String.format("%0" + minWidth + "d", absValue);
            } else if (format.equals("A")) {
                // Upper-case letters: A, B, C, ... Z, AA, AB, ...
                result = toAlphabetic(absValue, true);
            } else if (format.equals("a")) {
                // Lower-case letters: a, b, c, ... z, aa, ab, ...
                result = toAlphabetic(absValue, false);
            } else if (format.equals("I")) {
                // Upper-case Roman numerals
                result = toRoman(absValue, true);
            } else if (format.equals("i")) {
                // Lower-case Roman numerals
                result = toRoman(absValue, false);
            } else if (format.equals("W") || format.equals("w") || format.equals("Ww")) {
                // Words (English)
                result = toWords(absValue, format);
            } else if (format.matches("\\d+")) {
                // Numeric with minimum width
                int minWidth = format.length();
                result = String.format("%0" + minWidth + "d", absValue);
            } else if (format.contains(",") || format.contains("#")) {
                validateDecimalPicture(format, picture);
                result = formatDecimalWithGrouping(absValue, format);
            } else {
                // Default: decimal
                result = Long.toString(absValue);
            }
            
            if (negative) {
                result = "-" + result;
            }
            
            return prefix + result + suffix;
        }
        
        private String toAlphabetic(long value, boolean upperCase) {
            if (value <= 0) {
                return "";
            }
            StringBuilder sb = new StringBuilder();
            while (value > 0) {
                value--;  // Convert to 0-based
                int digit = (int)(value % 26);
                char c = (char)((upperCase ? 'A' : 'a') + digit);
                sb.insert(0, c);
                value /= 26;
            }
            return sb.toString();
        }
        
        private static final int MAX_ROMAN_NUMERAL = 3999;

        private String toRoman(long value, boolean upperCase) {
            if (value <= 0 || value > MAX_ROMAN_NUMERAL) {
                return Long.toString(value);  // Out of range for Roman numerals
            }
            
            String[] thousands = {"", "M", "MM", "MMM"};
            String[] hundreds = {"", "C", "CC", "CCC", "CD", "D", "DC", "DCC", "DCCC", "CM"};
            String[] tens = {"", "X", "XX", "XXX", "XL", "L", "LX", "LXX", "LXXX", "XC"};
            String[] ones = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX"};
            
            String result = thousands[(int)(value / 1000)] +
                           hundreds[(int)((value % 1000) / 100)] +
                           tens[(int)((value % 100) / 10)] +
                           ones[(int)(value % 10)];
            
            return upperCase ? result : result.toLowerCase();
        }
        
        /**
         * Validates a decimal picture string per F&amp;O spec: optional-digit-signs
         * (#) must precede all mandatory-digit-signs (0 or other Nd digits).
         */
        private void validateDecimalPicture(String format, String picture) throws XPathException {
            boolean seenMandatory = false;
            for (int i = 0; i < format.length(); i++) {
                char c = format.charAt(i);
                if (c == '#') {
                    if (seenMandatory) {
                        throw new XPathException("FODF1310: Invalid picture string '" +
                            picture + "': optional-digit-sign '#' must precede " +
                            "all mandatory-digit-signs");
                    }
                } else if (Character.getType(c) == Character.DECIMAL_DIGIT_NUMBER) {
                    seenMandatory = true;
                }
            }
        }
        
        /**
         * Formats a decimal number with grouping separator.
         * Picture format: [#]*[,][0]+
         * # = optional digit
         * , = grouping separator (default every 3 digits)
         * 0 = mandatory digit
         */
        private String formatDecimalWithGrouping(long value, String format) {
            // Parse the format to extract grouping separator and minimum digits
            char groupingSeparator = ',';
            int groupingSize = 3;
            int minDigits = 0;
            
            // Find the grouping separator position and minimum digit count
            int sepIndex = format.indexOf(',');
            if (sepIndex >= 0) {
                // Count digits after the separator to determine grouping size
                String afterSep = format.substring(sepIndex + 1);
                int digitsAfterSep = afterSep.replace("#", "").length();
                if (digitsAfterSep > 0) {
                    groupingSize = digitsAfterSep;
                }
            }
            
            // Count minimum required digits (0s in the format)
            for (char c : format.toCharArray()) {
                if (c == '0') {
                    minDigits++;
                }
            }
            
            // Format the number with minimum digits
            String numStr = Long.toString(value);
            while (numStr.length() < minDigits) {
                numStr = "0" + numStr;
            }
            
            // Add grouping separators
            if (sepIndex >= 0 && numStr.length() > groupingSize) {
                StringBuilder sb = new StringBuilder();
                int count = 0;
                for (int i = numStr.length() - 1; i >= 0; i--) {
                    if (count > 0 && count % groupingSize == 0) {
                        sb.insert(0, groupingSeparator);
                    }
                    sb.insert(0, numStr.charAt(i));
                    count++;
                }
                return sb.toString();
            }
            
            return numStr;
        }
        
        private String toWords(long value, String format) {
            if (value == 0) {
                return format.equals("W") ? "ZERO" : format.equals("w") ? "zero" : "Zero";
            }
            
            StringBuilder sb = new StringBuilder();
            buildWords(value, sb);
            return applyWordCase(sb.toString(), format);
        }
        
        private void buildWords(long value, StringBuilder sb) {
            String[] ones = {"", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
                            "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
                            "seventeen", "eighteen", "nineteen"};
            String[] tens = {"", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"};
            
            if (value < 20) {
                sb.append(ones[(int) value]);
            } else if (value < 100) {
                sb.append(tens[(int) (value / 10)]);
                if (value % 10 > 0) {
                    sb.append('-');
                    sb.append(ones[(int) (value % 10)]);
                }
            } else if (value < 1000) {
                sb.append(ones[(int) (value / 100)]);
                sb.append(" hundred");
                if (value % 100 > 0) {
                    sb.append(' ');
                    buildWords(value % 100, sb);
                }
            } else if (value < 1000000) {
                buildWords(value / 1000, sb);
                sb.append(" thousand");
                if (value % 1000 > 0) {
                    sb.append(' ');
                    buildWords(value % 1000, sb);
                }
            } else {
                sb.append(Long.toString(value));
            }
        }
        
        private String applyWordCase(String word, String format) {
            if (format.equals("W")) {
                return word.toUpperCase();
            } else if (format.equals("Ww")) {
                // Capitalize first letter of each word
                StringBuilder sb = new StringBuilder();
                boolean capitalizeNext = true;
                for (char c : word.toCharArray()) {
                    if (Character.isWhitespace(c) || c == '-') {
                        capitalizeNext = true;
                        sb.append(c);
                    } else if (capitalizeNext) {
                        sb.append(Character.toUpperCase(c));
                        capitalizeNext = false;
                    } else {
                        sb.append(c);
                    }
                }
                return sb.toString();
            }
            return word;  // lowercase
        }
    };

    /**
     * Helper to extract numeric values from a sequence or node-set.
     *
     * @param value the XPath value to extract numbers from
     * @return list of numeric values
     */
    private static List<Double> getNumericValues(XPathValue value) {
        List<Double> result = new ArrayList<>();
        
        if (value == null) {
            return result;
        }
        
        if (value instanceof XPathSequence) {
            XPathSequence seq = (XPathSequence) value;
            for (XPathValue item : seq) {
                result.add(item.asNumber());
            }
        } else if (value instanceof XPathNodeSet) {
            XPathNodeSet nodeSet = (XPathNodeSet) value;
            for (XPathNode node : nodeSet) {
                String str = node.getStringValue().trim();
                try {
                    result.add(Double.parseDouble(str));
                } catch (NumberFormatException e) {
                    result.add(Double.NaN);
                }
            }
        } else {
            result.add(value.asNumber());
        }
        
        return result;
    }

    /**
     * Helper to extract values from a sequence or node-set.
     *
     * @param value the XPath value to extract from
     * @return list of XPath values
     */
    private static List<XPathValue> getValues(XPathValue value) {
        List<XPathValue> result = new ArrayList<>();
        
        if (value == null) {
            return result;
        }
        
        if (value instanceof XPathSequence) {
            XPathSequence seq = (XPathSequence) value;
            for (XPathValue item : seq) {
                result.add(item);
            }
        } else if (value instanceof XPathNodeSet) {
            // Untyped atomic values from nodes are cast to xs:double
            // per the XPath spec for fn:max, fn:min, fn:avg, fn:sum
            XPathNodeSet nodeSet = (XPathNodeSet) value;
            for (XPathNode node : nodeSet) {
                String sv = node.getStringValue();
                double d;
                try {
                    d = Double.parseDouble(sv.trim());
                } catch (NumberFormatException e) {
                    d = Double.NaN;
                }
                result.add(XPathNumber.of(d));
            }
        } else {
            result.add(value);
        }
        
        return result;
    }

    /**
     * Returns all number functions (XPath 1.0 and 2.0/3.0).
     *
     * @return array of all number function implementations
     */
    public static Function[] getAll() {
        SequenceType D = SequenceType.DOUBLE;
        SequenceType DQ = SequenceType.DOUBLE_Q;
        SequenceType NQ = SequenceType.NUMERIC_Q;
        SequenceType N = SequenceType.NUMERIC;
        SequenceType IS = SequenceType.ITEM_STAR;
        SequenceType AQ = SequenceType.ANY_ATOMIC_Q;
        SequenceType I = SequenceType.INTEGER;
        SequenceType S = SequenceType.STRING;
        return new Function[] {
            typed(NUMBER,             D, IS),
            typed(SUM,                AQ, IS, AQ),
            typed(FLOOR,              NQ, NQ),
            typed(CEILING,            NQ, NQ),
            typed(ROUND,              NQ, NQ, I),
            typed(ABS,                NQ, NQ),
            typed(ROUND_HALF_TO_EVEN, NQ, NQ, I),
            typed(MIN,                AQ, IS, S),
            typed(MAX,                AQ, IS, S),
            typed(AVG,                AQ, IS),
            typed(FORMAT_INTEGER,     S, I, S, S),
        };
    }

}
