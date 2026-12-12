/*
 * CompiledStylesheet.java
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

import org.bluezoo.gonzalez.transform.runtime.AccessPolicy;
import org.bluezoo.gonzalez.schema.xsd.XSDSchema;
import org.bluezoo.gonzalez.schema.xsd.XSDSimpleType;
import org.bluezoo.gonzalez.schema.xsd.XSDType;
import org.bluezoo.gonzalez.transform.ast.XSLTNode.StreamingCapability;
import org.bluezoo.gonzalez.transform.ValidationMode;
import org.bluezoo.gonzalez.transform.runtime.OutputHandlerUtils;

import java.util.*;

import org.xml.sax.SAXException;

/**
 * A compiled XSLT stylesheet.
 *
 * <p>This class represents a fully compiled stylesheet ready for execution.
 * It contains:
 * <ul>
 *   <li>Template rules indexed by pattern and mode</li>
 *   <li>Named templates</li>
 *   <li>Global variables and parameters</li>
 *   <li>Attribute sets</li>
 *   <li>Output properties</li>
 *   <li>Key definitions</li>
 *   <li>Namespace aliases</li>
 *   <li>Whitespace stripping rules</li>
 * </ul>
 *
 * <p>Compiled stylesheets are thread-safe and reusable.
 *
 * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
 */
public final class CompiledStylesheet {

    private final AccessPolicy accessPolicy;

    private final List<TemplateRule> templateRules;
    private final Map<String, TemplateRule> namedTemplates;
    private final List<GlobalVariable> globalVariables;
    private final Map<String, AttributeSet> attributeSets;
    private final OutputProperties outputProperties;
    private final Map<String, List<KeyDefinition>> keyDefinitions;
    private final Map<String, NamespaceAlias> namespaceAliases;  // keyed by stylesheet URI
    private final List<SpaceDeclaration> stripSpaceDeclarations;
    private final List<SpaceDeclaration> preserveSpaceDeclarations;
    private final int ownPrecedence;
    // Legacy lists for backward compatibility
    private final List<String> stripSpaceElements;
    private final List<String> preserveSpaceElements;
    
    /**
     * Represents a strip-space or preserve-space declaration with import precedence.
     */
    public static class SpaceDeclaration {
        /**
         * The name test: {@code *}, a local name (no namespace), {@code {uri}local},
         * {@code {uri}*} or {@code {*}local}.
         */
        public final String pattern;
        /** Import precedence of the declaration; a higher value wins. */
        public final int importPrecedence;
        
        /**
         * Creates a declaration.
         *
         * @param pattern the name test, in the form described for {@link #pattern}
         * @param importPrecedence the import precedence of the declaration
         */
        public SpaceDeclaration(String pattern, int importPrecedence) {
            this.pattern = pattern;
            this.importPrecedence = importPrecedence;
        }
        
        /**
         * Returns the priority/specificity of this pattern.
         * Specific patterns (e.g., "foo" or "{uri}foo") have priority 0.
         * Wildcard patterns (e.g., "*" or "{uri}*") have priority -0.5.
         *
         * @return -0.5 for {@code *} and {@code {uri}*}, otherwise 0.0
         */
        public double getPriority() {
            if ("*".equals(pattern)) {
                return -0.5;
            }
            if (pattern.endsWith("}*")) {
                return -0.5;
            }
            return 0.0;
        }
    }
    private final StreamingCapability streamingCapability;
    private final Map<String, DecimalFormatInfo> decimalFormats;
    private final Map<String, CharacterMap> characterMaps;
    private final Map<String, Map<String, String>> outputAttributeValues;
    private final List<OutputDeclaration> importedOutputDeclarations;
    private final List<OutputDeclaration> ownOutputDeclarations;
    private final Map<String, OutputProperties> namedOutputProperties;
    private final Map<String, AccumulatorDefinition> accumulators;
    private final Map<String, ModeDeclaration> modeDeclarations;
    private final Map<String, Map<String, String>> modeConflicts;  // deferred per-attr XTSE0545
    private final Map<String, String> namespaceBindings;  // prefix -> URI from stylesheet
    private final Set<String> excludedNamespaceURIs;  // namespace URIs to exclude from output
    private final Map<String, UserFunction> userFunctions;  // keyed by namespace#localName#arity
    private final Map<String, XSDSchema> importedSchemas;  // namespace URI -> schema
    private final ValidationMode defaultValidation;  // from default-validation attr
    private final String baseURI;  // static base URI of the stylesheet
    private final double version;  // XSLT version (1.0, 2.0, 3.0)
    private final double processorVersion;  // max XSLT version the processor supports
    private final String defaultCollation;  // default collation URI (XSLT 2.0+)
    private final String defaultMode;  // XSLT 3.0 default-mode from stylesheet element
    private final String inputTypeAnnotations;  // XTSE0265 tracking
    
    // XSLT 3.0 global context item declaration
    private String globalContextItemType;  // as attribute
    private String globalContextItemUse;   // use attribute ("required", "optional", "absent")
    
    private boolean assertionsEnabled = true;  // \u00A719.2: implementation-defined
    
    // XSLT 3.0 package information
    private final String packageName;  // package name URI
    private final String packageVersion;  // package version string
    private PackageResolver packageResolver;  // for fn:transform() package access
    
    // Streamability analysis (set after build)
    private volatile StreamabilityAnalyzer.StylesheetStreamability streamabilityAnalysis;
    private List<org.bluezoo.gonzalez.transform.runtime.InternalAccumulator> internalAccumulators =
            java.util.Collections.emptyList();

    /**
     * Stores decimal format configuration for format-number().
     */
    public static class DecimalFormatInfo {
        /** The format name, or null for the default decimal format. */
        public final String name;
        /** Decimal separator, or the default '.' if the symbol is outside the BMP. */
        public final char decimalSeparator;
        /** Grouping separator, or the default ',' if the symbol is outside the BMP. */
        public final char groupingSeparator;
        /** String used to represent infinity. */
        public final String infinity;
        /** Minus sign, or the default '-' if the symbol is outside the BMP. */
        public final char minusSign;
        /** String used to represent NaN. */
        public final String nan;
        /** Percent sign, or the default '%' if the symbol is outside the BMP. */
        public final char percent;
        /** Per-mille sign, or the default U+2030 if the symbol is outside the BMP. */
        public final char perMille;
        /** Zero digit, or the default '0' if the symbol is outside the BMP. */
        public final char zeroDigit;
        /**
         * Optional digit placeholder, or the default '#' if the symbol is outside the BMP.
         */
        public final char digit;
        /**
         * Separator between sub-pictures, or the default ';' if the symbol is outside the BMP.
         */
        public final char patternSeparator;
        /** Exponent separator, or the default 'e' if the symbol is outside the BMP. */
        public final char exponentSeparator;
        
        // Code point values (support non-BMP characters)
        /** Code point of the decimal separator. */
        public final int decimalSeparatorCp;
        /** Code point of the grouping separator. */
        public final int groupingSeparatorCp;
        /** Code point of the minus sign. */
        public final int minusSignCp;
        /** Code point of the percent sign. */
        public final int percentCp;
        /** Code point of the per-mille sign. */
        public final int perMilleCp;
        /** Code point of the zero digit. */
        public final int zeroDigitCp;
        /** Code point of the optional digit placeholder. */
        public final int digitCp;
        /** Code point of the sub-picture separator. */
        public final int patternSeparatorCp;
        /** Code point of the exponent separator. */
        public final int exponentSeparatorCp;
        
        /**
         * Creates a decimal format with the default exponent separator. Only the
         * first code point of each single-character symbol is used.
         *
         * @param name the format name, or null for the default format
         * @param decimalSeparator the decimal separator, or null for '.'
         * @param groupingSeparator the grouping separator, or null for ','
         * @param infinity the infinity string, or null for "Infinity"
         * @param minusSign the minus sign, or null for '-'
         * @param nan the NaN string, or null for "NaN"
         * @param percent the percent sign, or null for '%'
         * @param perMille the per-mille sign, or null for U+2030
         * @param zeroDigit the zero digit, or null for '0'
         * @param digit the digit placeholder, or null for '#'
         * @param patternSeparator the sub-picture separator, or null for ';'
         */
        public DecimalFormatInfo(String name, String decimalSeparator, String groupingSeparator,
                String infinity, String minusSign, String nan, String percent,
                String perMille, String zeroDigit, String digit, String patternSeparator) {
            this(name, decimalSeparator, groupingSeparator, infinity, minusSign, nan,
                percent, perMille, zeroDigit, digit, patternSeparator, null);
        }
        
        /**
         * Creates a decimal format. Only the first code point of each
         * single-character symbol is used.
         *
         * @param name the format name, or null for the default format
         * @param decimalSeparator the decimal separator, or null for '.'
         * @param groupingSeparator the grouping separator, or null for ','
         * @param infinity the infinity string, or null for "Infinity"
         * @param minusSign the minus sign, or null for '-'
         * @param nan the NaN string, or null for "NaN"
         * @param percent the percent sign, or null for '%'
         * @param perMille the per-mille sign, or null for U+2030
         * @param zeroDigit the zero digit, or null for '0'
         * @param digit the digit placeholder, or null for '#'
         * @param patternSeparator the sub-picture separator, or null for ';'
         * @param exponentSeparator the exponent separator, or null for 'e'
         */
        public DecimalFormatInfo(String name, String decimalSeparator, String groupingSeparator,
                String infinity, String minusSign, String nan, String percent,
                String perMille, String zeroDigit, String digit, String patternSeparator,
                String exponentSeparator) {
            this.name = name;
            this.decimalSeparatorCp = firstCodePoint(decimalSeparator, '.');
            this.groupingSeparatorCp = firstCodePoint(groupingSeparator, ',');
            this.infinity = infinity != null ? infinity : "Infinity";
            this.minusSignCp = firstCodePoint(minusSign, '-');
            this.nan = nan != null ? nan : "NaN";
            this.percentCp = firstCodePoint(percent, '%');
            this.perMilleCp = firstCodePoint(perMille, '\u2030');
            this.zeroDigitCp = firstCodePoint(zeroDigit, '0');
            this.digitCp = firstCodePoint(digit, '#');
            this.patternSeparatorCp = firstCodePoint(patternSeparator, ';');
            this.exponentSeparatorCp = firstCodePoint(exponentSeparator, 'e');
            // BMP-safe char values for backward compatibility
            this.decimalSeparator = toBmpChar(this.decimalSeparatorCp, '.');
            this.groupingSeparator = toBmpChar(this.groupingSeparatorCp, ',');
            this.minusSign = toBmpChar(this.minusSignCp, '-');
            this.percent = toBmpChar(this.percentCp, '%');
            this.perMille = toBmpChar(this.perMilleCp, '\u2030');
            this.zeroDigit = toBmpChar(this.zeroDigitCp, '0');
            this.digit = toBmpChar(this.digitCp, '#');
            this.patternSeparator = toBmpChar(this.patternSeparatorCp, ';');
            this.exponentSeparator = toBmpChar(this.exponentSeparatorCp, 'e');
        }
        
        /**
         * Returns true if any symbol is a non-BMP (supplementary) code point.
         *
         * @return true if at least one symbol lies outside the BMP
         */
        public boolean hasNonBmpSymbols() {
            return Character.isSupplementaryCodePoint(decimalSeparatorCp)
                || Character.isSupplementaryCodePoint(groupingSeparatorCp)
                || Character.isSupplementaryCodePoint(minusSignCp)
                || Character.isSupplementaryCodePoint(percentCp)
                || Character.isSupplementaryCodePoint(perMilleCp)
                || Character.isSupplementaryCodePoint(zeroDigitCp)
                || Character.isSupplementaryCodePoint(digitCp)
                || Character.isSupplementaryCodePoint(patternSeparatorCp)
                || Character.isSupplementaryCodePoint(exponentSeparatorCp);
        }
        
        private static int firstCodePoint(String s, int defaultCp) {
            if (s == null || s.isEmpty()) {
                return defaultCp;
            }
            return s.codePointAt(0);
        }
        
        private static char toBmpChar(int cp, char defaultChar) {
            if (Character.isSupplementaryCodePoint(cp)) {
                return defaultChar;
            }
            return (char) cp;
        }
    }

    /**
     * Stores character map configuration for xsl:character-map (XSLT 2.0+).
     *
     * <p>A character map defines a set of character-to-string mappings that are
     * applied during serialization. Each mapping replaces a single character with
     * a string (which may include markup).
     */
    public static class CharacterMap {
        private final String name;
        private final Map<Integer, String> mappings;  // Unicode code points to strings
        private final List<String> useCharacterMaps;  // names of referenced character maps
        
        /**
         * Creates a new character map.
         *
         * @param name the name of the character map
         */
        public CharacterMap(String name) {
            this.name = name;
            this.mappings = new HashMap<>();
            this.useCharacterMaps = new ArrayList<>();
        }
        
        /**
         * Creates a character map with the given mappings.
         *
         * @param name the name of the character map
         * @param mappings the code point-to-string mappings
         * @param useCharacterMaps names of other character maps to include
         */
        public CharacterMap(String name, Map<Integer, String> mappings, List<String> useCharacterMaps) {
            this.name = name;
            this.mappings = new HashMap<>(mappings);
            this.useCharacterMaps = new ArrayList<>(useCharacterMaps);
        }
        
        /**
         * Adds a character mapping.
         *
         * @param codePoint the Unicode code point to replace
         * @param replacement the replacement string
         */
        public void addMapping(int codePoint, String replacement) {
            mappings.put(codePoint, replacement);
        }
        
        /**
         * Adds a reference to another character map.
         *
         * @param mapName the name of the referenced character map
         */
        public void addUseCharacterMap(String mapName) {
            useCharacterMaps.add(mapName);
        }
        
        /**
         * Returns the name of the character map.
         *
         * @return the name
         */
        public String getName() { return name; }
        /**
         * Returns the mappings declared directly in this map.
         *
         * @return an unmodifiable map of code point to replacement string
         */
        public Map<Integer, String> getMappings() { return Collections.unmodifiableMap(mappings); }
        /**
         * Returns the names of the other character maps this one includes.
         *
         * @return an unmodifiable list of names
         */
        public List<String> getUseCharacterMaps() { return Collections.unmodifiableList(useCharacterMaps); }
        
        /**
         * Applies this character map to a string.
         * Note: This does NOT recursively apply referenced character maps.
         *
         * @param input the input string
         * @return the string with character mappings applied
         */
        public String apply(String input) {
            if (mappings.isEmpty()) {
                return input;
            }
            StringBuilder result = new StringBuilder(input.length());
            int i = 0;
            while (i < input.length()) {
                int codePoint = input.codePointAt(i);
                String replacement = mappings.get(codePoint);
                if (replacement != null) {
                    result.append(replacement);
                } else {
                    result.appendCodePoint(codePoint);
                }
                i += Character.charCount(codePoint);
            }
            return result.toString();
        }
    }

    /**
     * Stores namespace alias information for xsl:namespace-alias.
     *
     * <p>Per XSLT 1.0 spec section 7.1.1, namespace aliasing maps a stylesheet
     * namespace URI to a result namespace URI. This allows generating elements
     * in the XSLT namespace (or any other) without the XSLT processor treating
     * them as instructions.
     */
    public static class NamespaceAlias {
        /** The result namespace URI to use in output. */
        public final String resultUri;
        /** The suggested prefix to use in output (may be empty for default namespace). */
        public final String resultPrefix;
        /** Import precedence level (higher = higher precedence). */
        public final int importPrecedence;
        
        /**
         * Creates a namespace alias.
         *
         * @param resultUri the result namespace URI (replacement)
         * @param resultPrefix the prefix to use in output
         */
        public NamespaceAlias(String resultUri, String resultPrefix) {
            this(resultUri, resultPrefix, 0);
        }
        
        /**
         * Creates a namespace alias with import precedence.
         *
         * @param resultUri the result namespace URI (replacement)
         * @param resultPrefix the prefix to use in output
         * @param importPrecedence the import precedence level
         */
        public NamespaceAlias(String resultUri, String resultPrefix, int importPrecedence) {
            this.resultUri = resultUri != null ? resultUri : "";
            this.resultPrefix = resultPrefix != null ? resultPrefix : "";
            this.importPrecedence = importPrecedence;
        }
        
        @Override
        public String toString() {
            return "NamespaceAlias[" + resultPrefix + " -> " + resultUri + "]";
        }
    }

    /**
     * Builder for creating compiled stylesheets.
     *
     * <p>The builder pattern is used to construct CompiledStylesheet instances
     * incrementally during stylesheet compilation. Methods return the builder
     * instance for method chaining.
     *
     * @author <a href="mailto:dog@gnu.org">Chris Burdess</a>
     */
    public static class Builder {

        private AccessPolicy accessPolicy = AccessPolicy.NONE;

        /**
         * Creates an empty builder. The stylesheet it builds may reach nothing
         * outside itself unless {@link #setAccessPolicy} is called.
         */
        public Builder() {
        }

        /**
         * Sets what the stylesheet may reach outside itself.
         *
         * @param policy the access policy
         */
        public void setAccessPolicy(AccessPolicy policy) {
            this.accessPolicy = policy;
        }
        private final List<TemplateRule> templateRules = new ArrayList<>();
        private final Map<String, TemplateRule> namedTemplates = new HashMap<>();
        private final List<GlobalVariable> globalVariables = new ArrayList<>();
        private final Map<String, AttributeSet> attributeSets = new HashMap<>();
        private OutputProperties outputProperties = new OutputProperties();
        private final Map<String, List<KeyDefinition>> keyDefinitions = new HashMap<>();
        private final Map<String, NamespaceAlias> namespaceAliases = new HashMap<>();  // keyed by stylesheet URI
        private final List<SpaceDeclaration> stripSpaceDeclarations = new ArrayList<>();
        private final List<SpaceDeclaration> preserveSpaceDeclarations = new ArrayList<>();
        private int currentImportPrecedence = 0;  // Tracks current import precedence level
        private final Map<String, DecimalFormatInfo> decimalFormats = new HashMap<>();
        private final Map<String, String[]> decimalFormatRaw = new HashMap<>();
        // Tracks decimal-format conflicts (XTSE1290) that may be resolved by higher-precedence overrides
        private final Map<String, String> decimalFormatConflicts = new HashMap<>();
        private final Map<String, CharacterMap> characterMaps = new HashMap<>();
        private final Map<String, Integer> characterMapPrecedence = new HashMap<>();
        private final Map<String, AccumulatorDefinition> accumulators = new HashMap<>();
        private final java.util.Set<String> ambiguousAccumulators = new java.util.HashSet<>();
        private final Map<String, ModeDeclaration> modeDeclarations = new HashMap<>();
        // Tracks mode conflicts (XTSE0545) that may be resolved by higher-precedence overrides
        private final Map<String, Map<String, String>> modeConflicts = new HashMap<>();
        // Tracks which mode conflicts were generated locally (not inherited from imports)
        private final Set<String> localModeConflicts = new HashSet<>();
        // Tracks which modes were merged from imports (different precedence - no conflict)
        private final Set<String> importedModes = new HashSet<>();
        private final Map<String, String> namespaceBindings = new HashMap<>();
        private final Set<String> attributeSetReferences = new HashSet<>();  // All use-attribute-sets references
        private final Set<String> excludedNamespaceURIs = new HashSet<>();
        private final Map<String, UserFunction> userFunctions = new HashMap<>();
        private final Map<String, XSDSchema> importedSchemas = new HashMap<>();
        // Tracks precedences from included stylesheets that need to be updated to final precedence
        private final Set<Integer> pendingIncludePrecedences = new HashSet<>();
        private int finalizedPrecedence = -1;
        private ValidationMode defaultValidation = ValidationMode.STRIP;
        private String baseURI;
        private double version = 1.0;
        private String defaultCollation;  // XSLT 2.0+ default-collation
        private String globalContextItemType;  // XSLT 3.0
        private String globalContextItemUse;   // XSLT 3.0
        private String packageName;  // XSLT 3.0 package name
        // Tracks output attributes per named output definition for XTSE1560 conflict detection
        // Key: output-name (empty string for unnamed), Value: map of attr-name -> attr-value
        private final Map<String, Map<String, String>> outputAttributeValues = new HashMap<>();
        // xsl:output declarations: those of imported modules, which have
        // lower precedence, and those of this module and what it includes
        private final List<OutputDeclaration> importedOutputDeclarations = new ArrayList<>();
        private final List<OutputDeclaration> ownOutputDeclarations = new ArrayList<>();
        // Tracks import precedence per output attribute for XTSE1560 conflict detection
        // Key: "outputName\0attrName", Value: import precedence at which the value was set
        private final Map<String, Integer> outputAttributePrecedence = new HashMap<>();
        private String packageVersion;  // XSLT 3.0 package version
        private String defaultMode;  // XSLT 3.0 default-mode from stylesheet element
        private String inputTypeAnnotations;  // XTSE0265: track across modules
        private String inputTypeAnnotationsConflict;  // XTSE0265: deferred error
        private double processorVersion = 3.0;  // max XSLT version the processor supports

        /**
         * Sets the base URI of the stylesheet.
         *
         * @param uri the base URI
         * @return this builder
         */
        public Builder setBaseURI(String uri) {
            this.baseURI = uri;
            return this;
        }

        /**
         * Sets the XSLT version.
         *
         * @param version the version (1.0, 2.0, or 3.0)
         * @return this builder
         */
        public Builder setVersion(double version) {
            this.version = version;
            return this;
        }

        /**
         * Sets the maximum XSLT version the processor supports. Used to
         * distinguish 2.0-processor behavior from 3.0-processor behavior
         * at runtime (e.g., XTTE1120 only applies to 2.0 processors).
         *
         * @param version the processor version (default 3.0)
         * @return this builder
         */
        public Builder setProcessorVersion(double version) {
            this.processorVersion = version;
            return this;
        }

        /**
         * Sets the default collation URI (XSLT 2.0+).
         *
         * @param collation the collation URI
         * @return this builder
         */
        public Builder setDefaultCollation(String collation) {
            this.defaultCollation = collation;
            return this;
        }

        /**
         * Returns the default collation set so far.
         *
         * @return the collation URI, or null if none has been set
         */
        public String getDefaultCollation() {
            return defaultCollation;
        }

        /**
         * Sets the global context item type (XSLT 3.0).
         *
         * @param type the expected type
         * @return this builder
         */
        public Builder setGlobalContextItemType(String type) {
            this.globalContextItemType = type;
            return this;
        }

        /**
         * Sets the global context item use (XSLT 3.0).
         *
         * @param use "required", "optional", or "absent"
         * @return this builder
         */
        public Builder setGlobalContextItemUse(String use) {
            this.globalContextItemUse = use;
            return this;
        }

        /**
         * Sets the package name (XSLT 3.0).
         *
         * @param name the package name (a URI)
         * @return this builder
         */
        public Builder setPackageName(String name) {
            this.packageName = name;
            return this;
        }

        /**
         * Sets the package version (XSLT 3.0).
         *
         * @param version the package version string
         * @return this builder
         */
        public Builder setPackageVersion(String version) {
            this.packageVersion = version;
            return this;
        }

        /**
         * Sets the default-mode from the stylesheet element (XSLT 3.0).
         *
         * @param mode the default mode name
         * @return this builder
         */
        public Builder setDefaultMode(String mode) {
            this.defaultMode = mode;
            return this;
        }

        /**
         * Sets the input-type-annotations value for XTSE0265 detection.
         *
         * @param value "strip", "preserve", or null
         */
        public void setInputTypeAnnotations(String value) {
            this.inputTypeAnnotations = value;
        }

        /**
         * Checks for conflicting input-type-annotations with an included/imported module.
         * Stores the error message for the compiler to throw as SAXException.
         */
        void checkInputTypeAnnotations(CompiledStylesheet other) {
            String otherIta = other.getInputTypeAnnotations();
            if (otherIta != null && inputTypeAnnotations != null
                    && !otherIta.equals(inputTypeAnnotations)) {
                inputTypeAnnotationsConflict = "XTSE0265: Conflicting values of " +
                        "input-type-annotations: '" + inputTypeAnnotations +
                        "' and '" + otherIta + "'";
            }
            if (otherIta != null && inputTypeAnnotations == null) {
                inputTypeAnnotations = otherIta;
            }
        }

        /**
         * Returns any input-type-annotations conflict error, or null.
         */
        String getInputTypeAnnotationsConflict() {
            return inputTypeAnnotationsConflict;
        }

        /**
         * Gets the package name.
         *
         * @return the package name, or null
         */
        public String getPackageName() {
            return packageName;
        }

        /**
         * Gets the package version.
         *
         * @return the package version, or null
         */
        public String getPackageVersion() {
            return packageVersion;
        }

        /**
         * Adds a template rule to the stylesheet.
         *
         * @param rule the template rule
         * @return this builder
         */
        public Builder addTemplateRule(TemplateRule rule) {
            templateRules.add(rule);
            if (rule.getName() != null) {
                namedTemplates.put(rule.getName(), rule);
            }
            return this;
        }

        /**
         * Adds a global variable or parameter.
         * If a variable with the same name already exists, it is replaced
         * (higher import precedence stylesheets add their variables later).
         *
         * @param variable the global variable
         * @return this builder
         * @throws javax.xml.transform.TransformerConfigurationException XTSE0630 if a
         *         variable or parameter of the same name has the same import precedence
         */
        public Builder addGlobalVariable(GlobalVariable variable) throws javax.xml.transform.TransformerConfigurationException {
            // Check for existing variable with same name
            for (int i = 0; i < globalVariables.size(); i++) {
                GlobalVariable existing = globalVariables.get(i);
                boolean sameNs = (existing.getNamespaceURI() == null && variable.getNamespaceURI() == null) ||
                                (existing.getNamespaceURI() != null && existing.getNamespaceURI().equals(variable.getNamespaceURI()));
                if (sameNs && existing.getLocalName().equals(variable.getLocalName())) {
                    // XTSE0630: Duplicate variable at same import precedence is an error
                    if (existing.getImportPrecedence() == variable.getImportPrecedence()) {
                        throw new javax.xml.transform.TransformerConfigurationException(
                            "XTSE0630: Duplicate global " + 
                            (variable.isParam() ? "parameter" : "variable") + 
                            " '" + variable.getName() + "' with same import precedence");
                    }
                    // Higher precedence wins - only replace if new variable has higher precedence
                    if (variable.getImportPrecedence() > existing.getImportPrecedence()) {
                        globalVariables.set(i, variable);
                    }
                    return this;
                }
            }
            globalVariables.add(variable);
            return this;
        }

        /**
         * Adds an attribute set to the stylesheet.
         * Per XSLT 1.0: Multiple attribute sets with the same name are merged.
         * Later definitions take precedence for conflicting attribute names.
         *
         * @param attributeSet the attribute set
         * @return this builder
         */
        public Builder addAttributeSet(AttributeSet attributeSet) {
            // Per XSLT 1.0: Multiple attribute sets with the same name are MERGED.
            // Later definitions take precedence for conflicting attribute names.
            // We store all definitions and merge them when retrieving.
            String name = attributeSet.getName();
            AttributeSet existing = attributeSets.get(name);
            if (existing != null) {
                // Merge: existing attributes first, then new ones (new takes precedence)
                attributeSet = existing.mergeWith(attributeSet);
            }
            attributeSets.put(name, attributeSet);
            return this;
        }

        /**
         * Returns an attribute set by name, or null if not found.
         *
         * @param name the attribute set name
         * @return the merged attribute set, or null if not found
         */
        public AttributeSet getAttributeSet(String name) {
            return attributeSets.get(name);
        }

        /**
         * Sets the output properties for the stylesheet.
         *
         * @param props the output properties
         * @return this builder
         */
        public Builder setOutputProperties(OutputProperties props) {
            this.outputProperties = props;
            return this;
        }

        /**
         * Adds what one xsl:output declaration specifies. The declarations
         * of one output definition add up, in order of import precedence.
         *
         * @param name the expanded name of the output definition, or null
         *        for the unnamed one
         * @param props what the declaration specifies
         * @return this builder
         */
        public Builder addOutputDeclaration(String name, OutputProperties props) {
            ownOutputDeclarations.add(new OutputDeclaration(name, props));
            return this;
        }

        /**
         * Merges an output attribute value, detecting XTSE1560 conflicts.
         *
         * <p>A conflict occurs when two declarations at the same import precedence
         * specify different values for the same attribute. A higher-precedence
         * declaration silently overrides any lower-precedence value.
         *
         * @param outputName the output definition name, or null for the unnamed one
         * @param attrName the serialisation attribute name
         * @param attrValue the value specified for it
         * @throws SAXException XTSE1560 if a declaration at the same import precedence
         *         gave a different value
         */
        public void mergeOutputAttribute(String outputName, String attrName, String attrValue)
                throws SAXException {
            String key = outputName != null ? outputName : "";
            Map<String, String> existing = outputAttributeValues.get(key);
            if (existing == null) {
                existing = new HashMap<>();
                outputAttributeValues.put(key, existing);
            }
            
            // Track precedence for conflict detection
            String precKey = key + "\0" + attrName;
            String oldValue = existing.get(attrName);
            Integer oldPrec = outputAttributePrecedence.get(precKey);
            if (oldValue != null && oldPrec != null) {
                if (currentImportPrecedence == oldPrec.intValue()) {
                    // Same precedence: conflict if values differ
                    if (!oldValue.equals(attrValue)) {
                        String defName = key.isEmpty() ? "unnamed" : "'" + key + "'";
                        throw new SAXException("XTSE1560: Conflicting values for " +
                            attrName + " in " + defName + " output definition: '" +
                            oldValue + "' vs '" + attrValue + "'");
                    }
                } else if (currentImportPrecedence < oldPrec.intValue()) {
                    // Lower precedence: ignore
                    return;
                }
            }
            
            existing.put(attrName, attrValue);
            outputAttributePrecedence.put(precKey, currentImportPrecedence);
        }

        /**
         * Registers a named output definition, creating an empty entry if needed.
         *
         * @param name the output definition name, or null for the unnamed one
         */
        public void registerOutputDefinition(String name) {
            String key = name != null ? name : "";
            if (!outputAttributeValues.containsKey(key)) {
                outputAttributeValues.put(key, new HashMap<String, String>());
            }
        }

        /**
         * Checks whether a named output definition exists.
         *
         * @param name the output definition name (expanded QName)
         * @return true if the named output definition has been declared
         */
        public boolean hasOutputDefinition(String name) {
            String key = name != null ? name : "";
            return outputAttributeValues.containsKey(key);
        }

        /**
         * Adds a key definition to the stylesheet.
         *
         * @param key the key definition
         * @return this builder
         * @throws SAXException XTSE1222 or XTSE1220 if the {@code composite} attribute
         *         or the collation differs from that of an earlier key of the same name
         */
        public Builder addKeyDefinition(KeyDefinition key) throws SAXException {
            String expandedName = key.getExpandedName();
            List<KeyDefinition> defs = keyDefinitions.get(expandedName);
            if (defs == null) {
                defs = new ArrayList<>();
                keyDefinitions.put(expandedName, defs);
            } else if (!defs.isEmpty()) {
                // XTSE1222: all xsl:key declarations with the same name must
                // have the same effective value of the composite attribute
                boolean existingComposite = defs.get(0).isComposite();
                if (key.isComposite() != existingComposite) {
                    throw new SAXException("XTSE1222: Conflicting 'composite' attribute " +
                        "values for xsl:key '" + expandedName + "'");
                }
                // XTSE1220: all xsl:key declarations with the same name must
                // have the same effective collation
                String existingColl = defs.get(0).getCollation();
                String newColl = key.getCollation();
                if (existingColl == null && newColl != null
                        || existingColl != null && !existingColl.equals(newColl)) {
                    throw new SAXException("XTSE1220: Conflicting collation values " +
                        "for xsl:key '" + expandedName + "'");
                }
            }
            defs.add(key);
            return this;
        }

        /**
         * Adds a namespace alias mapping.
         *
         * @param stylesheetUri the namespace URI in the stylesheet (to be replaced)
         * @param resultUri the namespace URI for the result (replacement)
         * @param resultPrefix the prefix to use in the result
         * @return this builder
         */
        public Builder addNamespaceAlias(String stylesheetUri, String resultUri, String resultPrefix) {
            namespaceAliases.put(stylesheetUri,
                new NamespaceAlias(resultUri, resultPrefix, currentImportPrecedence));
            return this;
        }
        
        /**
         * Adds a namespace alias mapping with explicit import precedence.
         *
         * @param stylesheetUri the namespace URI in the stylesheet (to be replaced)
         * @param resultUri the namespace URI for the result (replacement)
         * @param resultPrefix the prefix to use in the result
         * @param precedence the import precedence level
         * @return this builder
         */
        public Builder addNamespaceAlias(String stylesheetUri, String resultUri,
                String resultPrefix, int precedence) {
            namespaceAliases.put(stylesheetUri,
                new NamespaceAlias(resultUri, resultPrefix, precedence));
            return this;
        }

        /**
         * Returns the alias declared so far for a stylesheet namespace.
         *
         * @param stylesheetUri the namespace URI in the stylesheet
         * @return the alias, or null if none is declared
         */
        public NamespaceAlias getNamespaceAlias(String stylesheetUri) {
            return namespaceAliases.get(stylesheetUri);
        }

        /**
         * Adds an xsl:strip-space name test at the current import precedence.
         *
         * @param element the name test, in the form described for
         *         {@link SpaceDeclaration#pattern}
         * @return this builder
         */
        public Builder addStripSpaceElement(String element) {
            stripSpaceDeclarations.add(new SpaceDeclaration(element, currentImportPrecedence));
            return this;
        }

        /**
         * Adds an xsl:preserve-space name test at the current import precedence.
         *
         * @param element the name test, in the form described for
         *         {@link SpaceDeclaration#pattern}
         * @return this builder
         */
        public Builder addPreserveSpaceElement(String element) {
            preserveSpaceDeclarations.add(new SpaceDeclaration(element, currentImportPrecedence));
            return this;
        }
        
        /**
         * Sets the current import precedence level for subsequent declarations.
         * Higher values indicate higher precedence (main stylesheet over imported).
         *
         * @param precedence the import precedence level
         * @return this builder
         */
        public Builder setImportPrecedence(int precedence) {
            this.currentImportPrecedence = precedence;
            return this;
        }
        
        /**
         * Gets the current import precedence level.
         *
         * @return the current import precedence level
         */
        public int getImportPrecedence() {
            return currentImportPrecedence;
        }

        /**
         * Adds a namespace binding from the stylesheet.
         *
         * @param prefix the namespace prefix
         * @param uri the namespace URI
         * @return this builder
         */
        public Builder addNamespaceBinding(String prefix, String uri) {
            namespaceBindings.put(prefix, uri);
            return this;
        }
        
        /**
         * Adds a namespace URI to the exclude-result-prefixes set.
         *
         * @param uri the namespace URI to exclude from output
         * @return this builder
         */
        public Builder addExcludedNamespaceURI(String uri) {
            if (uri != null && !uri.isEmpty()) {
                excludedNamespaceURIs.add(uri);
            }
            return this;
        }
        
        /**
         * Adds a user-defined function to the stylesheet.
         *
         * @param function the user-defined function
         * @return this builder
         * @throws javax.xml.transform.TransformerConfigurationException XTSE0770 if a
         *         function with the same name and arity has the same import precedence
         */
        public Builder addUserFunction(UserFunction function)
                throws javax.xml.transform.TransformerConfigurationException {
            String key = function.getKey();
            UserFunction existing = userFunctions.get(key);
            if (existing != null
                    && existing.getImportPrecedence() == function.getImportPrecedence()) {
                throw new javax.xml.transform.TransformerConfigurationException(
                    "XTSE0770: Duplicate function '" + function.getLocalName() +
                    "' with arity " + function.getArity() +
                    " at the same import precedence");
            }
            userFunctions.put(key, function);
            return this;
        }
        
        /**
         * Checks if a user function with the given namespace URI and local
         * name has been registered (any arity).
         *
         * @param nsUri the function namespace URI
         * @param localName the function local name
         * @return true if a function of that name is registered
         */
        public boolean hasUserFunction(String nsUri, String localName) {
            String prefix = nsUri + "#" + localName + "#";
            for (String key : userFunctions.keySet()) {
                if (key.startsWith(prefix)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Returns the registered user functions map.
         *
         * @return the builder's own map, keyed by namespace#localName#arity
         */
        public Map<String, UserFunction> getUserFunctions() {
            return userFunctions;
        }

        /**
         * Adds an imported schema for schema-aware processing.
         *
         * @param schema the XSD schema to import
         * @return this builder
         */
        public Builder addImportedSchema(XSDSchema schema) {
            if (schema != null) {
                String ns = schema.getTargetNamespace();
                importedSchemas.put(ns != null ? ns : "", schema);
            }
            return this;
        }
        
        /**
         * Adds a decimal format definition.
         *
         * @param name the format name, or null for default
         * @param decimalSeparator the decimal separator string
         * @param groupingSeparator the grouping separator string
         * @param infinity the infinity string
         * @param minusSign the minus sign string
         * @param nan the NaN string
         * @param percent the percent string
         * @param perMille the per-mille string
         * @param zeroDigit the zero digit string
         * @param digit the digit placeholder string
         * @param patternSeparator the pattern separator string
         * @return this builder
         * @throws SAXException not thrown at present; conflicting values and duplicate
         *         symbols are reported by {@link #build(boolean)}
         */
        public Builder addDecimalFormat(String name, String decimalSeparator, String groupingSeparator,
                String infinity, String minusSign, String nan, String percent,
                String perMille, String zeroDigit, String digit, String patternSeparator)
                throws SAXException {
            return addDecimalFormat(name, decimalSeparator, groupingSeparator,
                infinity, minusSign, nan, percent, perMille, zeroDigit, digit,
                patternSeparator, null);
        }
        
        /**
         * Adds a decimal format definition, including an exponent separator. A null
         * argument keeps the value of an earlier declaration of the same format, if
         * there is one.
         *
         * @param name the format name, or null for the default format
         * @param decimalSeparator the decimal separator string
         * @param groupingSeparator the grouping separator string
         * @param infinity the infinity string
         * @param minusSign the minus sign string
         * @param nan the NaN string
         * @param percent the percent string
         * @param perMille the per-mille string
         * @param zeroDigit the zero digit string
         * @param digit the digit placeholder string
         * @param patternSeparator the pattern separator string
         * @param exponentSeparator the exponent separator string
         * @return this builder
         * @throws SAXException not thrown at present; conflicting values and duplicate
         *         symbols are reported by {@link #build(boolean)}
         */
        public Builder addDecimalFormat(String name, String decimalSeparator, String groupingSeparator,
                String infinity, String minusSign, String nan, String percent,
                String perMille, String zeroDigit, String digit, String patternSeparator,
                String exponentSeparator)
                throws SAXException {
            String key = name != null ? name : "";
            String[] existingRaw = decimalFormatRaw.get(key);
            if (existingRaw != null) {
                decimalSeparator = mergeRaw(decimalSeparator, existingRaw[0], "decimal-separator", name);
                groupingSeparator = mergeRaw(groupingSeparator, existingRaw[1], "grouping-separator", name);
                infinity = mergeRaw(infinity, existingRaw[2], "infinity", name);
                minusSign = mergeRaw(minusSign, existingRaw[3], "minus-sign", name);
                nan = mergeRaw(nan, existingRaw[4], "NaN", name);
                percent = mergeRaw(percent, existingRaw[5], "percent", name);
                perMille = mergeRaw(perMille, existingRaw[6], "per-mille", name);
                zeroDigit = mergeRaw(zeroDigit, existingRaw[7], "zero-digit", name);
                digit = mergeRaw(digit, existingRaw[8], "digit", name);
                patternSeparator = mergeRaw(patternSeparator, existingRaw[9], "pattern-separator", name);
                if (existingRaw.length > 10) {
                    exponentSeparator = mergeRaw(exponentSeparator, existingRaw[10], "exponent-separator", name);
                }
            } else {
                // Existing format from imports (lower precedence): override, don't error
                DecimalFormatInfo existingInfo = decimalFormats.get(key);
                if (existingInfo != null) {
                    decimalSeparator = mergeRaw(decimalSeparator, charToStr(existingInfo.decimalSeparator));
                    groupingSeparator = mergeRaw(groupingSeparator, charToStr(existingInfo.groupingSeparator));
                    infinity = mergeRaw(infinity, existingInfo.infinity);
                    minusSign = mergeRaw(minusSign, charToStr(existingInfo.minusSign));
                    nan = mergeRaw(nan, existingInfo.nan);
                    percent = mergeRaw(percent, charToStr(existingInfo.percent));
                    perMille = mergeRaw(perMille, charToStr(existingInfo.perMille));
                    zeroDigit = mergeRaw(zeroDigit, charToStr(existingInfo.zeroDigit));
                    digit = mergeRaw(digit, charToStr(existingInfo.digit));
                    patternSeparator = mergeRaw(patternSeparator, charToStr(existingInfo.patternSeparator));
                    exponentSeparator = mergeRaw(exponentSeparator, charToStr(existingInfo.exponentSeparator));
                }
            }
            decimalFormatRaw.put(key, new String[]{
                decimalSeparator, groupingSeparator, infinity, minusSign, nan,
                percent, perMille, zeroDigit, digit, patternSeparator, exponentSeparator
            });
            decimalFormats.put(key, new DecimalFormatInfo(name, decimalSeparator, groupingSeparator,
                infinity, minusSign, nan, percent, perMille, zeroDigit, digit, patternSeparator,
                exponentSeparator));
            return this;
        }
        
        private static void validateDistinctChars(String name, DecimalFormatInfo info)
                throws SAXException {
            char[] chars = {info.decimalSeparator, info.groupingSeparator, info.percent,
                           info.perMille, info.zeroDigit, info.digit, info.patternSeparator};
            String[] names = {"decimal-separator", "grouping-separator", "percent",
                             "per-mille", "zero-digit", "digit", "pattern-separator"};
            for (int i = 0; i < chars.length; i++) {
                for (int j = i + 1; j < chars.length; j++) {
                    if (chars[i] == chars[j]) {
                        String formatDesc = name != null ? "'" + name + "'" : "(default)";
                        throw new SAXException("XTSE1300: In decimal-format " + formatDesc +
                            ", " + names[i] + " and " + names[j] +
                            " must have distinct values (both are '" + chars[i] + "')");
                    }
                }
            }
        }
        
        private String mergeRaw(String newVal, String existingVal, String attrName,
                String formatName) {
            if (newVal != null) {
                // Record conflict (may be resolved by higher-precedence override later)
                if (existingVal != null && !newVal.equals(existingVal)) {
                    String key = formatName != null ? formatName : "";
                    String desc = formatName != null ? "'" + formatName + "'" : "(default)";
                    decimalFormatConflicts.put(key,
                        "XTSE1290: Conflicting values for " + attrName +
                        " in decimal-format " + desc + ": '" + existingVal +
                        "' vs '" + newVal + "'");
                }
                return newVal;
            }
            return existingVal;
        }

        private static String mergeRaw(String newVal, String existingVal) {
            if (newVal != null) {
                return newVal;
            }
            return existingVal;
        }
        
        private static String charToStr(char c) {
            return String.valueOf(c);
        }

        /**
         * Adds a character map definition.
         *
         * @param characterMap the character map
         * @return this builder
         * @throws SAXException XTSE1580 if a map of the same name has already been added
         *         at the current import precedence
         */
        public Builder addCharacterMap(CharacterMap characterMap) throws SAXException {
            String key = characterMap.getName() != null ? characterMap.getName() : "";
            CharacterMap existing = characterMaps.get(key);
            if (existing != null) {
                Integer existingPrec = characterMapPrecedence.get(key);
                if (existingPrec != null && existingPrec.intValue() == currentImportPrecedence) {
                    throw new SAXException("XTSE1580: Duplicate character-map name '" +
                        characterMap.getName() + "' at the same import precedence");
                }
            }
            characterMaps.put(key, characterMap);
            characterMapPrecedence.put(key, currentImportPrecedence);
            return this;
        }

        /**
         * Checks if a character map with the given name exists.
         *
         * @param name the character map name
         * @return true if a character map with this name exists
         */
        public boolean hasCharacterMap(String name) {
            String key = name != null ? name : "";
            return characterMaps.containsKey(key);
        }

        /**
         * Registers attribute set references from instructions (xsl:copy, xsl:element, etc).
         * These references will be validated during build().
         *
         * @param names whitespace-separated list of attribute set names
         */
        public void registerAttributeSetReferences(String names) {
            if (names == null || names.isEmpty()) {
                return;
            }
            for (String name : names.trim().split("\\s+")) {
                if (!name.isEmpty()) {
                    attributeSetReferences.add(name);
                }
            }
        }

        /**
         * Adds an accumulator definition.
         * Handles import precedence: higher precedence wins and resolves
         * any ambiguity from same-precedence duplicates at lower levels.
         *
         * @param accumulator the accumulator
         * @return this builder
         */
        public Builder addAccumulator(AccumulatorDefinition accumulator) {
            String expandedName = accumulator.getExpandedName();
            
            // Check for existing accumulator with same expanded name
            AccumulatorDefinition existing = findByExpandedName(expandedName);
            if (existing != null) {
                int existingPrec = existing.getImportPrecedence();
                int newPrec = accumulator.getImportPrecedence();
                if (newPrec > existingPrec) {
                    accumulators.remove(existing.getName());
                    accumulators.put(accumulator.getName(), accumulator);
                    ambiguousAccumulators.remove(expandedName);
                } else if (newPrec == existingPrec) {
                    accumulators.put(accumulator.getName(), accumulator);
                    ambiguousAccumulators.add(expandedName);
                }
            } else {
                accumulators.put(accumulator.getName(), accumulator);
            }
            return this;
        }

        private AccumulatorDefinition findByExpandedName(String expandedName) {
            for (AccumulatorDefinition def : accumulators.values()) {
                if (expandedName.equals(def.getExpandedName())) {
                    return def;
                }
            }
            return null;
        }

        /**
         * XTSE3350: checks for unresolved duplicate accumulator names.
         * Call after all imports/includes have been processed.
         *
         * @throws SAXException XTSE3350 if two accumulators of the same name remain at
         *         the same import precedence
         */
        public void validateAccumulatorNames() throws SAXException {
            if (!ambiguousAccumulators.isEmpty()) {
                String first = ambiguousAccumulators.iterator().next();
                throw new SAXException("XTSE3350: Duplicate accumulator name: " + first);
            }
        }

        /**
         * Returns an accumulator added so far.
         *
         * @param name the name, as given by {@link AccumulatorDefinition#getName()}
         * @return the accumulator, or null if not found
         */
        public AccumulatorDefinition getAccumulator(String name) {
            return accumulators.get(name);
        }

        /**
         * Returns the names of the accumulators added so far.
         *
         * @return a live view of the names
         */
        public java.util.Set<String> getAccumulatorNames() {
            return accumulators.keySet();
        }

        /**
         * Returns a mode declaration by name, or null if not found.
         *
         * @param name the mode name (null for default mode)
         * @return the mode declaration, or null
         */
        public ModeDeclaration getModeDeclaration(String name) {
            String key = name != null ? name : "#default";
            return modeDeclarations.get(key);
        }

        /**
         * Adds a mode declaration.
         *
         * @param mode the mode declaration
         * @return this builder
         */
        public Builder addModeDeclaration(ModeDeclaration mode) {
            String key = mode.getName() != null ? mode.getName() : "#default";
            ModeDeclaration existing = modeDeclarations.get(key);
            if (existing != null) {
                // Resolve pre-existing inherited conflicts first
                if (!localModeConflicts.contains(key)) {
                    resolveConflictsForAttributes(key, mode);
                }
                // Detect new conflicts only for same-precedence declarations.
                // If the existing mode came from an import (different precedence),
                // the new declaration simply overrides it - no conflict.
                if (!importedModes.contains(key)) {
                    Map<String, String> newConflicts =
                        mode.detectConflictsWith(existing);
                    if (newConflicts != null) {
                        Map<String, String> attrConflicts = modeConflicts.get(key);
                        if (attrConflicts == null) {
                            attrConflicts = new HashMap<>();
                            modeConflicts.put(key, attrConflicts);
                        }
                        attrConflicts.putAll(newConflicts);
                    }
                }
                mode = mode.mergeWith(existing);
            }
            modeDeclarations.put(key, mode);
            return this;
        }

        /**
         * Removes per-attribute conflicts that are resolved by the given
         * mode declaration's explicitly-set attributes.
         */
        private void resolveConflictsForAttributes(String modeKey,
                                                    ModeDeclaration mode) {
            Map<String, String> attrConflicts = modeConflicts.get(modeKey);
            if (attrConflicts == null) {
                return;
            }
            if (mode.isStreamableExplicit()) {
                attrConflicts.remove("streamable");
            }
            if (mode.isOnNoMatchExplicit()) {
                attrConflicts.remove("on-no-match");
            }
            if (mode.isOnMultipleMatchExplicit()) {
                attrConflicts.remove("on-multiple-match");
            }
            if (mode.isVisibilityExplicit()) {
                attrConflicts.remove("visibility");
            }
            if (mode.isUseAccumulatorsExplicit()) {
                attrConflicts.remove("use-accumulators");
            }
            if (attrConflicts.isEmpty()) {
                modeConflicts.remove(modeKey);
            }
        }

        /**
         * Records a deferred per-attribute mode conflict (XTSE0545).
         * The conflict may be resolved later by a higher-precedence override.
         *
         * @param modeKey the mode name, or "#default" for the default mode
         * @param attrName the xsl:mode attribute in conflict
         * @param message the error message to report if the conflict is not resolved
         */
        public void recordModeConflict(String modeKey, String attrName,
                                        String message) {
            Map<String, String> attrConflicts = modeConflicts.get(modeKey);
            if (attrConflicts == null) {
                attrConflicts = new HashMap<>();
                modeConflicts.put(modeKey, attrConflicts);
            }
            attrConflicts.put(attrName, message);
            localModeConflicts.add(modeKey);
        }

        /**
         * Merges an imported stylesheet into this builder.
         * 
         * <p>For imports, the imported stylesheet has lower precedence, so its
         * templates are added but won't override existing ones with the same pattern.
         *
         * @param imported the imported stylesheet
         * @param isImport true for xsl:import, false for xsl:include
         * @return this builder
         */
        public Builder merge(CompiledStylesheet imported, boolean isImport) {
            return merge(imported, isImport, false);
        }

        /**
         * Merges an imported or included stylesheet into this one.
         *
         * @param imported the imported stylesheet
         * @param isImport true for xsl:import, false for xsl:include
         * @param deferPrecedence true when the importing module's precedence will be
         *        finalized later (XSLT 3.0 late imports); existing declarations are
         *        kept because they will be promoted to higher precedence
         * @return this builder
         */
        public Builder merge(CompiledStylesheet imported, boolean isImport,
                             boolean deferPrecedence) {
            // Add template rules - for imports these have lower precedence
            for (TemplateRule rule : imported.getTemplateRules()) {
                templateRules.add(rule);
                if (rule.getName() != null) {
                    // For named templates, higher import precedence wins.
                    // If same precedence, later declaration wins.
                    TemplateRule existing = namedTemplates.get(rule.getName());
                    if (existing == null) {
                        namedTemplates.put(rule.getName(), rule);
                    } else if (!deferPrecedence
                            && rule.getImportPrecedence() > existing.getImportPrecedence()) {
                        namedTemplates.put(rule.getName(), rule);
                    } else if (rule.getImportPrecedence() == existing.getImportPrecedence() &&
                               rule.getDeclarationIndex() > existing.getDeclarationIndex()) {
                        namedTemplates.put(rule.getName(), rule);
                    }
                }
            }
            
            // Continue with rest of merge...
            mergeNonTemplates(imported, isImport, deferPrecedence);
            
            return this;
        }
        
        /**
         * Merges an included stylesheet, updating template precedences to match the including stylesheet.
         * 
         * <p>For includes, templates from the included stylesheet should have the SAME precedence
         * as the including stylesheet. This method creates new TemplateRule instances with the
         * correct precedence for templates that belong to the included stylesheet itself
         * (not its imports).
         *
         * @param included the included stylesheet
         * @param includingPrecedence the precedence of the including stylesheet
         * @return this builder
         */
        public Builder mergeInclude(CompiledStylesheet included, int includingPrecedence) {
            // Use the included stylesheet's own precedence level
            int includedOwnPrecedence = included.getOwnPrecedence();
            
            // Add template rules with updated precedence
            // Templates with the included stylesheet's own precedence get updated to the including precedence
            // Templates from imports (lower precedence) keep their original precedence
            for (TemplateRule rule : included.getTemplateRules()) {
                TemplateRule adjusted = rule;
                // Update precedence for templates that are at the included stylesheet's own level
                if (rule.getImportPrecedence() == includedOwnPrecedence) {
                    adjusted = new TemplateRule(
                        rule.getMatchPattern(),
                        rule.getName(),
                        rule.getMode(),
                        rule.getPriority(),
                        includingPrecedence,  // Use including stylesheet's precedence
                        rule.getDeclarationIndex(),
                        rule.getParameters(),
                        rule.getBody(),
                        rule.getAsType(),     // Preserve as attribute for type validation
                        rule.getVisibility()
                    );
                    adjusted.setParsedAsType(rule.getParsedAsType());
                    adjusted.setEffectiveVersion(rule.getEffectiveVersion());
                    adjusted.setDefiningStylesheet(rule.getDefiningStylesheet());
                }
                templateRules.add(adjusted);
                if (adjusted.getName() != null) {
                    // For named templates, higher import precedence wins
                    TemplateRule existing = namedTemplates.get(adjusted.getName());
                    if (existing == null) {
                        namedTemplates.put(adjusted.getName(), adjusted);
                    } else if (adjusted.getImportPrecedence() > existing.getImportPrecedence()) {
                        namedTemplates.put(adjusted.getName(), adjusted);
                    } else if (adjusted.getImportPrecedence() == existing.getImportPrecedence() &&
                               adjusted.getDeclarationIndex() > existing.getDeclarationIndex()) {
                        namedTemplates.put(adjusted.getName(), adjusted);
                    }
                }
            }
            
            // Merge non-template components
            mergeNonTemplates(included, false);  // false = include, not import
            
            return this;
        }
        
        /**
         * Merges an included stylesheet without updating precedences yet.
         * 
         * <p>Templates from the included stylesheet are added with their current precedences.
         * They will be updated to the including stylesheet's precedence later by
         * {@link #finalizePrecedence(int)}.
         *
         * @param included the included stylesheet
         * @return this builder
         */
        public Builder mergeIncludePending(CompiledStylesheet included) {
            // Use the included stylesheet's own precedence level (the one assigned
            // to its own declarations, not those inherited from its imports)
            int includedOwnPrecedence = included.getOwnPrecedence();
            
            // Mark this precedence for later update
            if (includedOwnPrecedence >= 0) {
                pendingIncludePrecedences.add(includedOwnPrecedence);
            }
            
            // Add template rules as-is (precedences will be updated later)
            for (TemplateRule rule : included.getTemplateRules()) {
                templateRules.add(rule);
                if (rule.getName() != null) {
                    TemplateRule existing = namedTemplates.get(rule.getName());
                    if (existing == null) {
                        namedTemplates.put(rule.getName(), rule);
                    } else if (rule.getImportPrecedence() > existing.getImportPrecedence()) {
                        namedTemplates.put(rule.getName(), rule);
                    } else if (rule.getImportPrecedence() == existing.getImportPrecedence() &&
                               rule.getDeclarationIndex() > existing.getDeclarationIndex()) {
                        namedTemplates.put(rule.getName(), rule);
                    }
                }
            }
            
            // Merge non-template components with deferred precedence: existing
            // components are not replaced because their precedence will be
            // finalized to a higher value later.
            mergeNonTemplates(included, false, true);
            
            // XTSE0265: check for conflicting input-type-annotations
            checkInputTypeAnnotations(included);
            
            return this;
        }
        
        /**
         * Merges non-template components from another stylesheet.
         *
         * @param imported the imported/included stylesheet
         * @param isImport true for xsl:import, false for xsl:include
         */
        private void mergeNonTemplates(CompiledStylesheet imported, boolean isImport) {
            mergeNonTemplates(imported, isImport, false);
        }

        /**
         * Merges non-template components from another stylesheet.
         *
         * @param imported the imported/included stylesheet
         * @param isImport true for xsl:import, false for xsl:include
         * @param deferPrecedence true when called from mergeIncludePending (existing
         *        components should not be replaced because they will be finalized
         *        to a higher precedence later)
         */
        private void mergeNonTemplates(CompiledStylesheet imported, boolean isImport,
                                       boolean deferPrecedence) {
            for (GlobalVariable var : imported.getGlobalVariables()) {
                boolean found = false;
                for (int i = 0; i < globalVariables.size(); i++) {
                    GlobalVariable existing = globalVariables.get(i);
                    boolean sameNs = (existing.getNamespaceURI() == null && var.getNamespaceURI() == null) ||
                                    (existing.getNamespaceURI() != null && existing.getNamespaceURI().equals(var.getNamespaceURI()));
                    if (sameNs && existing.getLocalName().equals(var.getLocalName())) {
                        found = true;
                        if (!deferPrecedence && var.getImportPrecedence() > existing.getImportPrecedence()) {
                            globalVariables.set(i, var);
                        }
                        break;
                    }
                }
                if (!found) {
                    globalVariables.add(var);
                }
            }
            
            // Merge attribute sets - must properly merge, not replace
            // Per XSLT spec: Multiple attribute sets with the same name are merged.
            // Later definitions (higher precedence) override for conflicting attribute names,
            // but non-conflicting attributes from both sets are included.
            for (Map.Entry<String, AttributeSet> entry : imported.attributeSets.entrySet()) {
                String name = entry.getKey();
                AttributeSet existing = attributeSets.get(name);
                if (existing != null) {
                    if (deferPrecedence) {
                        // Existing set's precedence will be finalized higher; keep it
                        attributeSets.put(name, entry.getValue().mergeWith(existing));
                    } else {
                        attributeSets.put(name, existing.mergeWith(entry.getValue()));
                    }
                } else {
                    attributeSets.put(name, entry.getValue());
                }
            }
            
            // Keep the output declarations in order of import precedence
            importedOutputDeclarations.addAll(imported.importedOutputDeclarations);
            if (isImport) {
                importedOutputDeclarations.addAll(imported.ownOutputDeclarations);
            } else {
                ownOutputDeclarations.addAll(imported.ownOutputDeclarations);
            }
            
            // Merge key definitions - multiple defs with same name are all active
            for (Map.Entry<String, List<KeyDefinition>> entry : imported.keyDefinitions.entrySet()) {
                List<KeyDefinition> existing = keyDefinitions.get(entry.getKey());
                if (existing == null) {
                    keyDefinitions.put(entry.getKey(), new ArrayList<>(entry.getValue()));
                } else {
                    existing.addAll(entry.getValue());
                }
            }
            
            // Add namespace aliases - first definition wins
            for (Map.Entry<String, NamespaceAlias> entry : imported.getNamespaceAliases().entrySet()) {
                if (!namespaceAliases.containsKey(entry.getKey())) {
                    namespaceAliases.put(entry.getKey(), entry.getValue());
                }
            }
            
            // Add whitespace handling rules with proper precedence
            // Imported declarations have lower precedence than existing ones
            for (SpaceDeclaration decl : imported.getStripSpaceDeclarations()) {
                // Add with lower precedence (imported declarations)
                stripSpaceDeclarations.add(new SpaceDeclaration(decl.pattern, decl.importPrecedence - 1));
            }
            for (SpaceDeclaration decl : imported.getPreserveSpaceDeclarations()) {
                // Add with lower precedence (imported declarations)
                preserveSpaceDeclarations.add(new SpaceDeclaration(decl.pattern, decl.importPrecedence - 1));
            }
            
            // Merge user-defined functions - higher import precedence wins
            for (Map.Entry<String, UserFunction> entry : imported.userFunctions.entrySet()) {
                String key = entry.getKey();
                UserFunction existing = userFunctions.get(key);
                if (existing == null) {
                    userFunctions.put(key, entry.getValue());
                } else if (!deferPrecedence && entry.getValue().getImportPrecedence() > existing.getImportPrecedence()) {
                    userFunctions.put(key, entry.getValue());
                }
            }
            
            // Add accumulators via addAccumulator for proper precedence handling
            for (AccumulatorDefinition acc : imported.accumulators.values()) {
                addAccumulator(acc);
            }
            
            // Propagate per-attribute mode conflicts from imported stylesheet
            for (Map.Entry<String, Map<String, String>> conflict
                    : imported.getModeConflicts().entrySet()) {
                String modeKey = conflict.getKey();
                Map<String, String> attrConflicts = modeConflicts.get(modeKey);
                if (attrConflicts == null) {
                    attrConflicts = new HashMap<>(conflict.getValue());
                    modeConflicts.put(modeKey, attrConflicts);
                } else {
                    for (Map.Entry<String, String> attr : conflict.getValue().entrySet()) {
                        if (!attrConflicts.containsKey(attr.getKey())) {
                            attrConflicts.put(attr.getKey(), attr.getValue());
                        }
                    }
                }
            }
            
            // Merge mode declarations - importing attributes take priority,
            // but unset attributes are inherited from imports
            for (Map.Entry<String, ModeDeclaration> entry : imported.modeDeclarations.entrySet()) {
                String key = entry.getKey();
                ModeDeclaration existing = modeDeclarations.get(key);
                if (existing == null) {
                    modeDeclarations.put(key, entry.getValue());
                    if (isImport) {
                        importedModes.add(key);
                    }
                } else {
                    // Detect cross-module attribute conflicts (same precedence)
                    if (!isImport) {
                        Map<String, String> newConflicts =
                            existing.detectConflictsWith(entry.getValue());
                        if (newConflicts != null) {
                            Map<String, String> attrConflicts = modeConflicts.get(key);
                            if (attrConflicts == null) {
                                attrConflicts = new HashMap<>();
                                modeConflicts.put(key, attrConflicts);
                            }
                            attrConflicts.putAll(newConflicts);
                        }
                    }
                    // For imports, resolve per-attribute conflicts
                    if (isImport) {
                        resolveConflictsForAttributes(key, existing);
                    }
                    modeDeclarations.put(key, existing.mergeWith(entry.getValue()));
                }
            }
            
            // Merge decimal formats - merge attributes from imports
            for (Map.Entry<String, DecimalFormatInfo> entry : imported.decimalFormats.entrySet()) {
                String key = entry.getKey();
                DecimalFormatInfo importedInfo = entry.getValue();
                if (!decimalFormats.containsKey(key)) {
                    decimalFormats.put(key, importedInfo);
                } else {
                    // Current stylesheet has higher precedence: resolve any conflicts
                    decimalFormatConflicts.remove(key);
                    // Merge: current stylesheet attributes take precedence
                    String[] raw = decimalFormatRaw.get(key);
                    if (raw != null) {
                        String ds = mergeRaw(raw[0], charToStr(importedInfo.decimalSeparator));
                        String gs = mergeRaw(raw[1], charToStr(importedInfo.groupingSeparator));
                        String inf = mergeRaw(raw[2], importedInfo.infinity);
                        String ms = mergeRaw(raw[3], charToStr(importedInfo.minusSign));
                        String n = mergeRaw(raw[4], importedInfo.nan);
                        String pct = mergeRaw(raw[5], charToStr(importedInfo.percent));
                        String pm = mergeRaw(raw[6], charToStr(importedInfo.perMille));
                        String zd = mergeRaw(raw[7], charToStr(importedInfo.zeroDigit));
                        String dg = mergeRaw(raw[8], charToStr(importedInfo.digit));
                        String ps = mergeRaw(raw[9], charToStr(importedInfo.patternSeparator));
                        decimalFormats.put(key, new DecimalFormatInfo(
                            importedInfo.name, ds, gs, inf, ms, n, pct, pm, zd, dg, ps));
                    }
                }
            }
            
            // Add character maps - first definition wins
            for (Map.Entry<String, CharacterMap> entry : imported.characterMaps.entrySet()) {
                if (!characterMaps.containsKey(entry.getKey())) {
                    characterMaps.put(entry.getKey(), entry.getValue());
                }
            }
            
            // Merge output attribute values - first definition wins
            for (Map.Entry<String, Map<String, String>> entry
                    : imported.outputAttributeValues.entrySet()) {
                if (!outputAttributeValues.containsKey(entry.getKey())) {
                    outputAttributeValues.put(entry.getKey(),
                        new HashMap<String, String>(entry.getValue()));
                }
            }
        }

        /**
         * Sets the default validation mode for the stylesheet.
         *
         * @param mode the validation mode
         * @return this builder
         */
        public Builder setDefaultValidation(ValidationMode mode) {
            this.defaultValidation = mode;
            return this;
        }

        /**
         * Finalizes template precedences, updating:
         * <ul>
         *   <li>Templates with precedence -1 (main stylesheet's own templates)</li>
         *   <li>Templates with pending include precedences (included stylesheets)</li>
         * </ul>
         * 
         * <p>This is called after all includes have been processed to ensure
         * all templates that should share the main stylesheet's precedence get the
         * correct (high) value.
         *
         * @param finalPrecedence the final import precedence for this stylesheet
         * @return this builder
         */
        public Builder finalizePrecedence(int finalPrecedence) {
            return finalizePrecedence(-1, finalPrecedence, -1);
        }

        /**
         * Finalizes template and variable precedences. Updates declarations at
         * the old precedence, -1, or pending include precedences to the final value.
         * Also sets minImportPrecedence on the current module's templates for
         * correct apply-imports scoping.
         *
         * @param ownPrecedence the stylesheet's initial precedence (to be promoted)
         * @param finalPrecedence the final precedence value
         * @param minImportedPrecedence lowest precedence from imported modules, or -1 if none
         * @return this builder
         */
        public Builder finalizePrecedence(int ownPrecedence, int finalPrecedence,
                                          int minImportedPrecedence) {
            this.finalizedPrecedence = finalPrecedence;
            // Start with direct imports' minimum precedence
            int effectiveMinImport = minImportedPrecedence >= 0
                ? minImportedPrecedence : finalPrecedence;
            // Also consider imports brought in through included stylesheets:
            // included templates share our precedence, so their import subtrees
            // become part of our import subtree
            for (int i = 0; i < templateRules.size(); i++) {
                TemplateRule rule = templateRules.get(i);
                if (pendingIncludePrecedences.contains(rule.getImportPrecedence())) {
                    int ruleMin = rule.getMinImportPrecedence();
                    if (ruleMin >= 0 && ruleMin < effectiveMinImport) {
                        effectiveMinImport = ruleMin;
                    }
                }
            }
            for (int i = 0; i < templateRules.size(); i++) {
                TemplateRule rule = templateRules.get(i);
                boolean isUnassigned = rule.getImportPrecedence() == -1
                    && rule.getDefiningStylesheet() == null;
                if (isUnassigned
                        || rule.getImportPrecedence() == ownPrecedence
                        || pendingIncludePrecedences.contains(rule.getImportPrecedence())) {
                    TemplateRule adjusted = new TemplateRule(
                        rule.getMatchPattern(),
                        rule.getName(),
                        rule.getMode(),
                        rule.getPriority(),
                        finalPrecedence,
                        rule.getDeclarationIndex(),
                        rule.getParameters(),
                        rule.getBody(),
                        rule.getAsType(),
                        rule.getVisibility()
                    );
                    adjusted.setParsedAsType(rule.getParsedAsType());
                    adjusted.setEffectiveVersion(rule.getEffectiveVersion());
                    adjusted.setMinImportPrecedence(effectiveMinImport);
                    adjusted.setDefiningStylesheet(rule.getDefiningStylesheet());
                    templateRules.set(i, adjusted);
                    if (adjusted.getName() != null) {
                        namedTemplates.put(adjusted.getName(), adjusted);
                    }
                }
            }
            // Also update global variables at unassigned, ownPrecedence, or pending include precedences
            for (int i = 0; i < globalVariables.size(); i++) {
                GlobalVariable var = globalVariables.get(i);
                if ((var.getImportPrecedence() == -1)
                        || var.getImportPrecedence() == ownPrecedence
                        || pendingIncludePrecedences.contains(var.getImportPrecedence())) {
                    globalVariables.set(i, var.withImportPrecedence(finalPrecedence));
                }
            }
            // Also update user functions (skip package-imported ones at -1)
            for (Map.Entry<String, UserFunction> entry : userFunctions.entrySet()) {
                UserFunction fn = entry.getValue();
                boolean fnUnassigned = fn.getImportPrecedence() == -1
                    && fn.getDefiningStylesheet() == null;
                if (fnUnassigned
                        || fn.getImportPrecedence() == ownPrecedence
                        || pendingIncludePrecedences.contains(fn.getImportPrecedence())) {
                    entry.setValue(fn.withImportPrecedence(finalPrecedence));
                }
            }
            pendingIncludePrecedences.clear();
            return this;
        }

        /**
         * Builds the compiled stylesheet.
         * Validates attribute-set references and other constraints.
         *
         * @return the compiled stylesheet
         * @throws javax.xml.transform.TransformerConfigurationException if validation fails
         */
        public CompiledStylesheet build() throws javax.xml.transform.TransformerConfigurationException {
            return build(true);
        }

        /**
         * Follows the sets that an attribute set uses, depth first.
         *
         * @param setName the set to check, which is known to be declared
         * @param path the sets on the way to this one
         * @param acyclic the sets already found to lead to no cycle
         */
        private void checkAttributeSetCycle(String setName, Set<String> path,
                Set<String> acyclic)
                throws javax.xml.transform.TransformerConfigurationException {
            if (acyclic.contains(setName)) {
                return;
            }
            if (!path.add(setName)) {
                throw new javax.xml.transform.TransformerConfigurationException(
                    "XTSE0720: Attribute-set '" + setName + "' uses itself");
            }
            for (String refName : attributeSets.get(setName).getUseAttributeSets()) {
                checkAttributeSetCycle(refName, path, acyclic);
            }
            path.remove(setName);
            acyclic.add(setName);
        }

        /**
         * Builds the compiled stylesheet, optionally skipping cross-reference validation.
         * Sub-stylesheets (imported/included) skip validation since references may
         * target definitions in sibling or parent stylesheets.
         *
         * @param validateReferences true to validate attribute-set and character-map references
         * @return the compiled stylesheet
         * @throws javax.xml.transform.TransformerConfigurationException if validation fails
         */
        public CompiledStylesheet build(boolean validateReferences) throws javax.xml.transform.TransformerConfigurationException {
            // XTSE0545: throw for any unresolved mode conflicts.
            // Only check when validateReferences is true (top-level build).
            // Sub-stylesheets may have conflicts resolved by a higher-precedence parent.
            if (validateReferences && !modeConflicts.isEmpty()) {
                Map<String, String> firstAttrConflicts =
                    modeConflicts.values().iterator().next();
                String firstConflict = firstAttrConflicts.values().iterator().next();
                throw new javax.xml.transform.TransformerConfigurationException(firstConflict);
            }
            // XTSE1290: throw for any unresolved decimal-format conflicts.
            // Only check when validateReferences is true (top-level build).
            // Sub-stylesheets may have conflicts resolved by a higher-precedence parent.
            if (validateReferences && !decimalFormatConflicts.isEmpty()) {
                String firstConflict = decimalFormatConflicts.values().iterator().next();
                throw new javax.xml.transform.TransformerConfigurationException(firstConflict);
            }
            // Validate decimal-format distinctness (XTSE1300)
            for (Map.Entry<String, DecimalFormatInfo> entry : decimalFormats.entrySet()) {
                try {
                    validateDistinctChars(entry.getKey().isEmpty() ? null : entry.getKey(), entry.getValue());
                } catch (SAXException e) {
                    throw new javax.xml.transform.TransformerConfigurationException(e.getMessage());
                }
            }
            
            if (validateReferences) {
                // Validate attribute-set references (XTSE0710)
                // Check references from attribute-set declarations
                for (AttributeSet attrSet : attributeSets.values()) {
                    if (attrSet.getUseAttributeSets() != null) {
                        for (String refName : attrSet.getUseAttributeSets()) {
                            if (!attributeSets.containsKey(refName)) {
                                throw new javax.xml.transform.TransformerConfigurationException(
                                    "XTSE0710: Attribute-set '" + attrSet.getName() + 
                                    "' references undefined attribute-set '" + refName + "'");
                            }
                        }
                    }
                }
                // XTSE0720: no set may use itself, directly or indirectly
                Set<String> acyclic = new HashSet<>();
                for (String setName : attributeSets.keySet()) {
                    checkAttributeSetCycle(setName, new HashSet<String>(), acyclic);
                }
                // Check references from instructions (xsl:copy, xsl:element, literal result elements)
                for (String refName : attributeSetReferences) {
                    if (!attributeSets.containsKey(refName)) {
                        throw new javax.xml.transform.TransformerConfigurationException(
                            "XTSE0710: use-attribute-sets references undefined attribute-set '" + refName + "'");
                    }
                }
            
                // Validate character-map references (XTSE1590)
                checkOutputCharacterMaps(importedOutputDeclarations);
                checkOutputCharacterMaps(ownOutputDeclarations);
                for (CharacterMap charMap : characterMaps.values()) {
                    for (String refName : charMap.getUseCharacterMaps()) {
                        if (!characterMaps.containsKey(refName)) {
                            throw new javax.xml.transform.TransformerConfigurationException(
                                "XTSE1590: character-map '" + charMap.getName() + 
                                "' references undefined character-map '" + refName + "'");
                        }
                    }
                }
            
                // Validate character-map circular references (XTSE1600)
                for (CharacterMap charMap : characterMaps.values()) {
                    Set<String> visited = new HashSet<>();
                    if (hasCircularReference(charMap.getName(), visited)) {
                        throw new javax.xml.transform.TransformerConfigurationException(
                            "XTSE1600: Circular reference in character-map '" + charMap.getName() + "'");
                    }
                }
            }
            
            // Validate strip-space/preserve-space conflicts at same precedence (XTSE0270)
            for (SpaceDeclaration strip : stripSpaceDeclarations) {
                for (SpaceDeclaration preserve : preserveSpaceDeclarations) {
                    if (strip.pattern.equals(preserve.pattern) &&
                            strip.importPrecedence == preserve.importPrecedence) {
                        throw new javax.xml.transform.TransformerConfigurationException(
                            "XTSE0270: The same NameTest '" + strip.pattern +
                            "' appears in both xsl:strip-space and xsl:preserve-space " +
                            "at the same import precedence");
                    }
                }
            }
            
            // Validate duplicate named templates with same import precedence (XTSE0660)
            Map<String, List<TemplateRule>> namedTemplatesByName = new HashMap<>();
            for (TemplateRule rule : templateRules) {
                if (rule.getName() != null) {
                    namedTemplatesByName.computeIfAbsent(rule.getName(), k -> new ArrayList<>()).add(rule);
                }
            }
            for (Map.Entry<String, List<TemplateRule>> entry : namedTemplatesByName.entrySet()) {
                List<TemplateRule> templates = entry.getValue();
                if (templates.size() > 1) {
                    // Check for duplicates at the same precedence level
                    int maxPrecedence = 0;
                    for (TemplateRule t : templates) {
                        if (t.getImportPrecedence() > maxPrecedence) {
                            maxPrecedence = t.getImportPrecedence();
                        }
                    }
                    int countAtMaxPrecedence = 0;
                    for (TemplateRule t : templates) {
                        if (t.getImportPrecedence() == maxPrecedence) {
                            countAtMaxPrecedence++;
                        }
                    }
                    if (countAtMaxPrecedence > 1) {
                        throw new javax.xml.transform.TransformerConfigurationException(
                            "XTSE0660: Duplicate named template '" + entry.getKey() + 
                            "' with same import precedence");
                    }
                }
            }
            
            return new CompiledStylesheet(this);
        }
        
        private void checkOutputCharacterMaps(List<OutputDeclaration> declarations)
                throws javax.xml.transform.TransformerConfigurationException {
            for (int i = 0; i < declarations.size(); i++) {
                for (String mapName : declarations.get(i).properties.getUseCharacterMaps()) {
                    if (!characterMaps.containsKey(mapName)) {
                        throw new javax.xml.transform.TransformerConfigurationException(
                            "XTSE1590: use-character-maps in xsl:output references "
                            + "undefined character-map '" + mapName + "'");
                    }
                }
            }
        }

        /**
         * Checks for circular references in character maps.
         */
        private boolean hasCircularReference(String mapName, Set<String> visited) {
            if (visited.contains(mapName)) {
                return true;  // Circular reference detected
            }
            CharacterMap charMap = characterMaps.get(mapName);
            if (charMap == null) {
                return false;  // Reference not found (handled by XTSE1590 check)
            }
            visited.add(mapName);
            for (String refName : charMap.getUseCharacterMaps()) {
                if (hasCircularReference(refName, new HashSet<>(visited))) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * Returns what this stylesheet may reach outside itself.
     *
     * @return the access policy
     */
    public AccessPolicy getAccessPolicy() {
        return accessPolicy;
    }

    private CompiledStylesheet(Builder builder) {
        this.accessPolicy = builder.accessPolicy;
        this.templateRules = Collections.unmodifiableList(new ArrayList<>(builder.templateRules));
        this.namedTemplates = Collections.unmodifiableMap(new HashMap<>(builder.namedTemplates));
        this.globalVariables = Collections.unmodifiableList(new ArrayList<>(builder.globalVariables));
        this.attributeSets = Collections.unmodifiableMap(new HashMap<>(builder.attributeSets));
        this.ownPrecedence = builder.finalizedPrecedence;
        Map<String, List<KeyDefinition>> keyDefsCopy = new HashMap<>();
        for (Map.Entry<String, List<KeyDefinition>> entry : builder.keyDefinitions.entrySet()) {
            keyDefsCopy.put(entry.getKey(), Collections.unmodifiableList(new ArrayList<>(entry.getValue())));
        }
        this.keyDefinitions = Collections.unmodifiableMap(keyDefsCopy);
        this.namespaceAliases = Collections.unmodifiableMap(new HashMap<>(builder.namespaceAliases));
        this.stripSpaceDeclarations = Collections.unmodifiableList(new ArrayList<>(builder.stripSpaceDeclarations));
        this.preserveSpaceDeclarations = Collections.unmodifiableList(new ArrayList<>(builder.preserveSpaceDeclarations));
        // Build legacy lists for backward compatibility
        List<String> stripPatterns = new ArrayList<>();
        for (SpaceDeclaration decl : builder.stripSpaceDeclarations) {
            if (!stripPatterns.contains(decl.pattern)) {
                stripPatterns.add(decl.pattern);
            }
        }
        this.stripSpaceElements = Collections.unmodifiableList(stripPatterns);
        List<String> preservePatterns = new ArrayList<>();
        for (SpaceDeclaration decl : builder.preserveSpaceDeclarations) {
            if (!preservePatterns.contains(decl.pattern)) {
                preservePatterns.add(decl.pattern);
            }
        }
        this.preserveSpaceElements = Collections.unmodifiableList(preservePatterns);
        this.decimalFormats = Collections.unmodifiableMap(new HashMap<>(builder.decimalFormats));
        this.characterMaps = Collections.unmodifiableMap(new HashMap<>(builder.characterMaps));
        Map<String, Map<String, String>> oavCopy = new HashMap<>();
        for (Map.Entry<String, Map<String, String>> entry : builder.outputAttributeValues.entrySet()) {
            oavCopy.put(entry.getKey(), Collections.unmodifiableMap(new HashMap<>(entry.getValue())));
        }
        this.outputAttributeValues = Collections.unmodifiableMap(oavCopy);
        this.importedOutputDeclarations =
            new ArrayList<OutputDeclaration>(builder.importedOutputDeclarations);
        this.ownOutputDeclarations =
            new ArrayList<OutputDeclaration>(builder.ownOutputDeclarations);
        this.namedOutputProperties = new HashMap<String, OutputProperties>();
        OutputProperties unnamed = new OutputProperties();
        unnamed.merge(builder.outputProperties);
        addOutputDeclarations(importedOutputDeclarations, unnamed);
        addOutputDeclarations(ownOutputDeclarations, unnamed);
        this.outputProperties = unnamed;
        this.accumulators = Collections.unmodifiableMap(new HashMap<>(builder.accumulators));
        this.modeDeclarations = new HashMap<>(builder.modeDeclarations);
        Map<String, Map<String, String>> conflictsCopy = new HashMap<>();
        for (Map.Entry<String, Map<String, String>> e : builder.modeConflicts.entrySet()) {
            conflictsCopy.put(e.getKey(),
                Collections.unmodifiableMap(new HashMap<>(e.getValue())));
        }
        this.modeConflicts = Collections.unmodifiableMap(conflictsCopy);
        this.namespaceBindings = Collections.unmodifiableMap(new HashMap<>(builder.namespaceBindings));
        this.excludedNamespaceURIs = Collections.unmodifiableSet(new HashSet<>(builder.excludedNamespaceURIs));
        this.userFunctions = Collections.unmodifiableMap(new HashMap<>(builder.userFunctions));
        this.importedSchemas = Collections.unmodifiableMap(new HashMap<>(builder.importedSchemas));
        this.defaultValidation = builder.defaultValidation;
        this.baseURI = builder.baseURI;
        this.version = builder.version;
        this.processorVersion = builder.processorVersion;
        this.defaultCollation = builder.defaultCollation;
        this.globalContextItemType = builder.globalContextItemType;
        this.globalContextItemUse = builder.globalContextItemUse;
        this.packageName = builder.packageName;
        this.packageVersion = builder.packageVersion;
        this.defaultMode = builder.defaultMode;
        this.inputTypeAnnotations = builder.inputTypeAnnotations;
        this.streamingCapability = computeStreamingCapability();
    }

    private StreamingCapability computeStreamingCapability() {
        StreamingCapability result = StreamingCapability.FULL;
        for (TemplateRule rule : templateRules) {
            StreamingCapability ruleCap = rule.getStreamingCapability();
            if (ruleCap.ordinal() > result.ordinal()) {
                result = ruleCap;
            }
        }
        return result;
    }

    /**
     * Returns the precedence level assigned to this stylesheet's own declarations
     * (as opposed to declarations inherited from imports).
     *
     * @return the own precedence level, or -1 if not yet finalized
     */
    public int getOwnPrecedence() {
        return ownPrecedence;
    }

    /**
     * Returns all template rules.
     *
     * @return the template rules (immutable)
     */
    public List<TemplateRule> getTemplateRules() {
        return templateRules;
    }

    /**
     * Returns a named template.
     *
     * @param name the template name
     * @return the template, or null if not found
     */
    public TemplateRule getNamedTemplate(String name) {
        return namedTemplates.get(name);
    }

    /**
     * Returns all global variables.
     *
     * @return the global variables (immutable)
     */
    public List<GlobalVariable> getGlobalVariables() {
        return globalVariables;
    }

    /**
     * Returns all required parameters (XSLT 2.0+).
     * These are global parameters with required="yes" that must have values
     * supplied during transformation.
     *
     * @return list of required parameter names (immutable)
     */
    public List<GlobalVariable> getRequiredParameters() {
        List<GlobalVariable> required = new ArrayList<>();
        for (GlobalVariable var : globalVariables) {
            if (var.isParam() && var.isRequired()) {
                required.add(var);
            }
        }
        return Collections.unmodifiableList(required);
    }

    /**
     * Returns an attribute set.
     *
     * @param name the attribute set name
     * @return the attribute set, or null if not found
     */
    public AttributeSet getAttributeSet(String name) {
        return attributeSets.get(name);
    }

    /**
     * Returns all attribute sets.
     *
     * @return immutable map of attribute set name to attribute set
     */
    public Map<String, AttributeSet> getAttributeSets() {
        return Collections.unmodifiableMap(attributeSets);
    }

    /**
     * Returns the output properties.
     *
     * @return the output properties
     */
    public OutputProperties getOutputProperties() {
        return outputProperties;
    }

    /**
     * Returns the output properties of a named output definition.
     *
     * @param name the expanded name of the output definition
     * @return its properties, or null if there is no such definition
     */
    public OutputProperties getOutputProperties(String name) {
        return namedOutputProperties.get(name);
    }

    /**
     * Applies declarations to the definitions that they belong to.
     *
     * @param declarations the declarations, lowest precedence first
     * @param unnamed the unnamed output definition
     */
    private void addOutputDeclarations(List<OutputDeclaration> declarations,
            OutputProperties unnamed) {
        for (int i = 0; i < declarations.size(); i++) {
            OutputDeclaration declaration = declarations.get(i);
            OutputProperties target = unnamed;
            if (declaration.name != null) {
                target = namedOutputProperties.get(declaration.name);
                if (target == null) {
                    target = new OutputProperties();
                    namedOutputProperties.put(declaration.name, target);
                }
            }
            target.merge(declaration.properties);
        }
    }

    /** What one xsl:output declaration specifies. */
    private static final class OutputDeclaration {
        /** The expanded name, or null for the unnamed output definition. */
        final String name;
        final OutputProperties properties;

        OutputDeclaration(String name, OutputProperties properties) {
            this.name = (name == null || name.isEmpty()) ? null : name;
            this.properties = properties;
        }
    }

    /**
     * Returns the first key definition for the given name, or null if not found.
     *
     * @param name the key name
     * @return the first key definition, or null if not found
     */
    public KeyDefinition getKeyDefinition(String name) {
        List<KeyDefinition> defs = keyDefinitions.get(name);
        if (defs != null && !defs.isEmpty()) {
            return defs.get(0);
        }
        return null;
    }

    /**
     * Returns all key definitions for the given name.
     * Multiple xsl:key elements with the same name are all active.
     *
     * @param name the key name
     * @return the list of key definitions (empty if none found)
     */
    public List<KeyDefinition> getKeyDefinitions(String name) {
        List<KeyDefinition> defs = keyDefinitions.get(name);
        if (defs != null) {
            return defs;
        }
        return Collections.emptyList();
    }

    /**
     * Returns the base URI of the stylesheet.
     *
     * <p>This is typically the URI from which the stylesheet was loaded,
     * potentially modified by xml:base attributes.
     *
     * @return the stylesheet base URI, or null if not set
     */
    public String getBaseURI() {
        return baseURI;
    }

    /**
     * Returns the XSLT version of this stylesheet.
     *
     * @return the version (1.0, 2.0, or 3.0)
     */
    public double getVersion() {
        return version;
    }

    /**
     * Returns the maximum XSLT version the processor supports. This
     * determines processor-level behavior such as whether XTTE1120
     * applies (2.0 only) or atomic values are allowed in
     * group-starting/ending-with patterns (3.0).
     *
     * @return the processor version (default 3.0)
     */
    public double getProcessorVersion() {
        return processorVersion;
    }

    /**
     * Returns whether xsl:assert instructions are enabled.
     *
     * @return true if xsl:assert instructions are evaluated
     */
    public boolean isAssertionsEnabled() {
        return assertionsEnabled;
    }

    /**
     * Sets whether xsl:assert instructions are enabled (&sect;19.2).
     *
     * @param enabled true to evaluate xsl:assert instructions
     */
    public void setAssertionsEnabled(boolean enabled) {
        this.assertionsEnabled = enabled;
    }

    /**
     * Returns the stylesheet-level default-mode (XSLT 3.0).
     *
     * @return the default mode name, or null for unnamed mode
     */
    public String getDefaultMode() {
        return defaultMode;
    }

    /**
     * Returns the input-type-annotations value (XSLT 2.0+).
     *
     * @return "strip", "preserve", or null if unspecified
     */
    public String getInputTypeAnnotations() {
        return inputTypeAnnotations;
    }

    /**
     * Returns the package name (XSLT 3.0).
     *
     * @return the package name URI, or null if not a package
     */
    public String getPackageName() {
        return packageName;
    }

    /**
     * Returns the package version (XSLT 3.0).
     *
     * @return the package version string, or null if not a package
     */
    public String getPackageVersion() {
        return packageVersion;
    }

    /**
     * Sets the package resolver for fn:transform() access.
     *
     * @param resolver the package resolver, or null
     */
    public void setPackageResolver(PackageResolver resolver) {
        this.packageResolver = resolver;
    }

    /**
     * Returns the package resolver.
     *
     * @return the package resolver, or null if none has been set
     */
    public PackageResolver getPackageResolver() {
        return packageResolver;
    }

    /**
     * Returns the default collation URI (XSLT 2.0+).
     *
     * <p>The default collation is used when no explicit collation is specified
     * for operations like xsl:sort, string comparison functions, and value/general
     * comparisons.
     *
     * @return the default collation URI, or null for Unicode codepoint collation
     */
    public String getDefaultCollation() {
        return defaultCollation;
    }

    /**
     * Returns a decimal format.
     *
     * @param name the format name, or null for the default format
     * @return the decimal format, or null if not found
     */
    public DecimalFormatInfo getDecimalFormat(String name) {
        return decimalFormats.get(name != null ? name : "");
    }

    /**
     * Returns a character map by name.
     *
     * @param name the name (or empty string for unnamed)
     * @return the character map, or null if not found
     */
    public CharacterMap getCharacterMap(String name) {
        return characterMaps.get(name != null ? name : "");
    }

    /**
     * Returns all character maps.
     *
     * @return map of name to CharacterMap (immutable)
     */
    public Map<String, CharacterMap> getCharacterMaps() {
        return characterMaps;
    }

    /**
     * Applies all the specified character maps to a string.
     * Resolves use-character-maps references recursively.
     *
     * @param input the input string
     * @param mapNames the names of character maps to apply
     * @return the string with all character mappings applied
     */
    public String applyCharacterMaps(String input, List<String> mapNames) {
        if (mapNames == null || mapNames.isEmpty()) {
            return input;
        }
        
        // Build combined mapping from all character maps
        Map<Integer, String> combinedMappings = new HashMap<>();
        Set<String> visited = new HashSet<>();
        for (String mapName : mapNames) {
            collectMappings(mapName, combinedMappings, visited);
        }
        
        if (combinedMappings.isEmpty()) {
            return input;
        }
        
        // Apply mappings (code point aware for supplementary characters)
        StringBuilder result = new StringBuilder(input.length());
        int i = 0;
        while (i < input.length()) {
            int codePoint = input.codePointAt(i);
            String replacement = combinedMappings.get(codePoint);
            if (replacement != null) {
                result.append(replacement);
            } else {
                result.appendCodePoint(codePoint);
            }
            i += Character.charCount(codePoint);
        }
        return result.toString();
    }
    
    /**
     * Recursively collects mappings from a character map and its referenced maps.
     */
    private void collectMappings(String mapName, Map<Integer, String> mappings, Set<String> visited) {
        if (visited.contains(mapName)) {
            return;  // Avoid circular references
        }
        visited.add(mapName);
        
        CharacterMap map = characterMaps.get(mapName);
        if (map == null) {
            return;
        }
        
        // First, process referenced character maps (lower precedence)
        for (String refName : map.getUseCharacterMaps()) {
            collectMappings(refName, mappings, visited);
        }
        
        // Then add this map's mappings (higher precedence - overwrites)
        mappings.putAll(map.getMappings());
    }

    /**
     * Returns namespace aliases.
     *
     * @return map of stylesheet namespace URI to NamespaceAlias (immutable)
     */
    public Map<String, NamespaceAlias> getNamespaceAliases() {
        return namespaceAliases;
    }
    
    /**
     * Gets the namespace alias for a stylesheet namespace URI.
     *
     * @param stylesheetUri the namespace URI in the stylesheet
     * @return the alias, or null if no alias defined
     */
    public NamespaceAlias getNamespaceAlias(String stylesheetUri) {
        return namespaceAliases.get(stylesheetUri != null ? stylesheetUri : "");
    }

    /**
     * Returns the streaming capability of this stylesheet.
     *
     * @return the streaming capability
     */
    public StreamingCapability getStreamingCapability() {
        return streamingCapability;
    }

    /**
     * Sets the streamability analysis results.
     *
     * @param analysis the analysis results
     */
    public void setStreamabilityAnalysis(StreamabilityAnalyzer.StylesheetStreamability analysis) {
        this.streamabilityAnalysis = analysis;
    }

    /**
     * Returns the streamability analysis results.
     *
     * @return the analysis results, or null if not yet analyzed
     */
    public StreamabilityAnalyzer.StylesheetStreamability getStreamabilityAnalysis() {
        return streamabilityAnalysis;
    }

    /**
     * Sets synthetic internal accumulators for 1.0/2.0 streaming patterns.
     *
     * @param accumulators the internal accumulators (may be null)
     */
    void setInternalAccumulators(
            List<org.bluezoo.gonzalez.transform.runtime.InternalAccumulator> accumulators) {
        this.internalAccumulators = accumulators != null
                ? java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(accumulators))
                : java.util.Collections.emptyList();
    }

    /**
     * Returns synthetic internal accumulators for streaming 1.0/2.0 patterns.
     *
     * @return the internal accumulators (never null)
     */
    public List<org.bluezoo.gonzalez.transform.runtime.InternalAccumulator> getInternalAccumulators() {
        return internalAccumulators;
    }

    /**
     * Returns true when streamability analysis says the stylesheet needs no
     * free-ranging buffering. Used as a signal for future primary-source
     * streaming; the default JAXP path still builds a tree until incremental
     * apply-templates streaming is complete.
     *
     * @return true if analysis reports {@code BufferingStrategy.NONE}
     */
    boolean shouldStreamPrimarySource() {
        StreamabilityAnalyzer.StylesheetStreamability analysis = streamabilityAnalysis;
        return analysis != null && analysis.isFullyStreamable();
    }

    /**
     * Returns the list of elements for which whitespace should be stripped.
     *
     * @return the strip-space elements (immutable)
     */
    public List<String> getStripSpaceElements() {
        return stripSpaceElements;
    }

    /**
     * Returns the list of elements for which whitespace should be preserved.
     *
     * @return the preserve-space elements (immutable)
     */
    public List<String> getPreserveSpaceElements() {
        return preserveSpaceElements;
    }
    
    /**
     * Returns the strip-space declarations with import precedence information.
     *
     * @return the strip-space declarations (immutable)
     */
    public List<SpaceDeclaration> getStripSpaceDeclarations() {
        return stripSpaceDeclarations;
    }
    
    /**
     * Returns the preserve-space declarations with import precedence information.
     *
     * @return the preserve-space declarations (immutable)
     */
    public List<SpaceDeclaration> getPreserveSpaceDeclarations() {
        return preserveSpaceDeclarations;
    }

    /**
     * Returns true if whitespace should be stripped for the given element.
     * Uses import precedence and priority to resolve conflicts.
     *
     * @param namespaceURI the element namespace
     * @param localName the element local name
     * @return true if whitespace should be stripped
     */
    public boolean shouldStripWhitespace(String namespaceURI, String localName) {
        // Find the highest-precedence matching strip declaration
        SpaceDeclaration bestStrip = null;
        for (SpaceDeclaration decl : stripSpaceDeclarations) {
            if (matchesSpacePattern(decl.pattern, namespaceURI, localName)) {
                if (bestStrip == null || 
                    decl.importPrecedence > bestStrip.importPrecedence ||
                    (decl.importPrecedence == bestStrip.importPrecedence && 
                     decl.getPriority() > bestStrip.getPriority())) {
                    bestStrip = decl;
                }
            }
        }
        
        // Find the highest-precedence matching preserve declaration
        SpaceDeclaration bestPreserve = null;
        for (SpaceDeclaration decl : preserveSpaceDeclarations) {
            if (matchesSpacePattern(decl.pattern, namespaceURI, localName)) {
                if (bestPreserve == null || 
                    decl.importPrecedence > bestPreserve.importPrecedence ||
                    (decl.importPrecedence == bestPreserve.importPrecedence && 
                     decl.getPriority() > bestPreserve.getPriority())) {
                    bestPreserve = decl;
                }
            }
        }
        
        // If no matches, default is to preserve (not strip)
        if (bestStrip == null) {
            return false;
        }
        if (bestPreserve == null) {
            return true;
        }
        
        // Both match - compare by import precedence
        if (bestStrip.importPrecedence > bestPreserve.importPrecedence) {
            return true;  // Strip has higher precedence
        }
        if (bestPreserve.importPrecedence > bestStrip.importPrecedence) {
            return false;  // Preserve has higher precedence
        }
        
        // Same import precedence - compare by priority (specificity)
        if (bestStrip.getPriority() > bestPreserve.getPriority()) {
            return true;  // Strip is more specific
        }
        if (bestPreserve.getPriority() > bestStrip.getPriority()) {
            return false;  // Preserve is more specific
        }
        
        // Equal precedence and priority - preserve wins (safer default)
        return false;
    }
    
    /**
     * Checks if an element matches a strip-space/preserve-space pattern.
     */
    private boolean matchesSpacePattern(String pattern, String namespaceURI, String localName) {
        if ("*".equals(pattern)) {
            return true;
        }
        if (pattern.startsWith("{")) {
            // Clark notation: {uri}localname, {uri}*, or {*}localname
            int closeBrace = pattern.indexOf('}');
            if (closeBrace > 0) {
                String patternUri = pattern.substring(1, closeBrace);
                String patternLocal = pattern.substring(closeBrace + 1);
                
                // Check namespace match (unless * meaning any namespace)
                if (!"*".equals(patternUri)) {
                    String elemUri = OutputHandlerUtils.effectiveUri(namespaceURI);
                    if (!patternUri.equals(elemUri)) {
                        return false;
                    }
                }
                
                // Check local name match
                return "*".equals(patternLocal) || patternLocal.equals(localName);
            }
        }
        // Simple local name - matches elements in no namespace
        if (namespaceURI != null && !namespaceURI.isEmpty()) {
            return false;
        }
        return pattern.equals(localName);
    }

    /**
     * Returns an accumulator definition.
     *
     * @param name the accumulator name
     * @return the accumulator, or null if not found
     */
    public AccumulatorDefinition getAccumulator(String name) {
        return accumulators.get(name);
    }

    /**
     * Returns all accumulator definitions.
     *
     * @return map of name to accumulator (immutable)
     */
    public Map<String, AccumulatorDefinition> getAccumulators() {
        return accumulators;
    }

    /**
     * Returns a mode declaration.
     *
     * @param name the mode name, or null for default mode
     * @return the mode declaration, or null if not found
     */
    public ModeDeclaration getModeDeclaration(String name) {
        String key = name != null ? name : "#default";
        return modeDeclarations.get(key);
    }

    /**
     * Returns all mode declarations.
     *
     * @return map of name to mode declaration (immutable)
     */
    public Map<String, ModeDeclaration> getModeDeclarations() {
        return Collections.unmodifiableMap(modeDeclarations);
    }

    /**
     * Downgrades a mode to non-streamable for streaming fallback (\u00A719.10).
     * Called when a streamable mode contains non-streamable templates.
     *
     * @param key the mode key ("#default" for the default mode)
     */
    void downgradeMode(String key) {
        ModeDeclaration mode = modeDeclarations.get(key);
        if (mode != null) {
            modeDeclarations.put(key, mode.withStreamableDisabled());
        }
    }

    /**
     * Returns deferred per-attribute mode conflicts (XTSE0545) from this stylesheet.
     *
     * @return map of mode name to conflicting attribute name to error message
     */
    public Map<String, Map<String, String>> getModeConflicts() {
        return modeConflicts;
    }

    /**
     * Returns the namespace bindings from the stylesheet.
     * These are used to resolve namespace prefixes in variable references.
     *
     * @return map of prefix to namespace URI (immutable)
     */
    public Map<String, String> getNamespaceBindings() {
        return namespaceBindings;
    }

    /**
     * Resolves a namespace prefix using the stylesheet bindings.
     *
     * @param prefix the namespace prefix
     * @return the namespace URI, or null if not found
     */
    public String resolveNamespacePrefix(String prefix) {
        return namespaceBindings.get(prefix);
    }

    /**
     * Returns the set of namespace URIs excluded from result output.
     * These are URIs from prefixes listed in exclude-result-prefixes.
     *
     * @return set of excluded namespace URIs (immutable)
     */
    public Set<String> getExcludedNamespaceURIs() {
        return excludedNamespaceURIs;
    }

    /**
     * Checks if a namespace URI should be excluded from result output.
     *
     * @param uri the namespace URI to check
     * @return true if the URI should be excluded
     */
    public boolean isExcludedNamespace(String uri) {
        return uri != null && excludedNamespaceURIs.contains(uri);
    }

    /**
     * Returns all user-defined functions.
     *
     * @return immutable map of functions keyed by namespace#localName#arity
     */
    public Map<String, UserFunction> getUserFunctions() {
        return userFunctions;
    }

    /**
     * Gets a user-defined function by namespace, name, and arity.
     *
     * @param namespaceURI the function namespace URI
     * @param localName the function local name
     * @param arity the number of arguments
     * @return the function, or null if not found
     */
    public UserFunction getUserFunction(String namespaceURI, String localName, int arity) {
        String key = namespaceURI + "#" + localName + "#" + arity;
        return userFunctions.get(key);
    }

    /**
     * Tests if a user-defined function exists.
     *
     * @param namespaceURI the function namespace URI
     * @param localName the function local name
     * @param arity the number of arguments
     * @return true if the function exists
     */
    public boolean hasUserFunction(String namespaceURI, String localName, int arity) {
        return getUserFunction(namespaceURI, localName, arity) != null;
    }

    /**
     * Returns all imported schemas.
     *
     * @return immutable map of schemas keyed by namespace URI
     */
    public Map<String, XSDSchema> getImportedSchemas() {
        return importedSchemas;
    }

    /**
     * Gets an imported schema by namespace URI.
     *
     * @param namespaceURI the schema namespace URI
     * @return the schema, or null if not found
     */
    public XSDSchema getImportedSchema(String namespaceURI) {
        String effectiveUri = OutputHandlerUtils.effectiveUri(namespaceURI);
        return importedSchemas.get(effectiveUri);
    }

    /**
     * Looks up a type from imported schemas.
     *
     * @param namespaceURI the type namespace URI
     * @param localName the type local name
     * @return the type definition, or null if not found
     */
    public XSDType getImportedType(String namespaceURI, String localName) {
        XSDSchema schema = getImportedSchema(namespaceURI);
        if (schema != null) {
            return schema.getType(localName);
        }
        return null;
    }

    /**
     * Looks up a simple type from imported schemas.
     *
     * @param namespaceURI the type namespace URI
     * @param localName the type local name
     * @return the simple type, or null if not found or not a simple type
     */
    public XSDSimpleType getImportedSimpleType(String namespaceURI, String localName) {
        XSDType type = getImportedType(namespaceURI, localName);
        if (type instanceof XSDSimpleType) {
            return (XSDSimpleType) type;
        }
        return null;
    }

    /**
     * Returns the default validation mode for the stylesheet.
     *
     * <p>This is set by the default-validation attribute on xsl:stylesheet.
     * It applies to instructions that construct elements or attributes
     * when they don't have an explicit validation attribute.
     *
     * @return the default validation mode (defaults to STRIP)
     */
    public ValidationMode getDefaultValidation() {
        return defaultValidation;
    }

    // ========================================================================
    // XSLT 3.0 Global Context Item
    // ========================================================================

    /**
     * Sets the global context item type (from xsl:global-context-item as attribute).
     *
     * @param type the expected type (e.g., "element()")
     */
    public void setGlobalContextItemType(String type) {
        this.globalContextItemType = type;
    }

    /**
     * Returns the global context item type.
     *
     * @return the type, or null if not declared
     */
    public String getGlobalContextItemType() {
        return globalContextItemType;
    }

    /**
     * Sets the global context item use (from xsl:global-context-item use attribute).
     *
     * @param use "required", "optional", or "absent"
     */
    public void setGlobalContextItemUse(String use) {
        this.globalContextItemUse = use;
    }

    /**
     * Returns the global context item use.
     *
     * @return "required", "optional", "absent", or null (defaults to "optional")
     */
    public String getGlobalContextItemUse() {
        return globalContextItemUse;
    }

    /**
     * Creates a new builder.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

}
