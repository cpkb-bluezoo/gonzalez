/*
 * ContentModelValidator.java
 * Copyright (C) 2025 Chris Burdess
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

package org.bluezoo.gonzalez;

import org.bluezoo.gonzalez.ElementDeclaration.ContentModel;
import org.bluezoo.gonzalez.ElementDeclaration.ContentModel.NodeType;

/**
 * Validates element content against DTD-declared content models.
 * 
 * <p>This validator implements a streaming content model validator that tracks
 * element children as they are encountered and validates them against the
 * content model declared in the DTD.
 * 
 * <p>Content models can be:
 * <ul>
 * <li>EMPTY - no content allowed (no children, no text except whitespace)</li>
 * <li>ANY - any content allowed (no validation)</li>
 * <li>Mixed - (#PCDATA|elem1|elem2)* - text and specific elements</li>
 * <li>Element - structured content with sequences and choices</li>
 * </ul>
 * 
 * <p>For element content models, each child is matched as it is encountered,
 * with the {@link ContentAutomaton} of the model; the children are not kept.
 * 
 * @author <a href='mailto:dog@gnu.org'>Chris Burdess</a>
 */
class ContentModelValidator {
    
    private final ElementDeclaration elementDecl;
    /** The match of element content, or null for other content. */
    private final ContentAutomaton.Match match;
    /** What was first wrong with the element content, if anything. */
    private String mismatch;
    private String lastChild;
    
    /**
     * Creates a new content model validator for an element.
     * 
     * @param elementDecl the element declaration from the DTD
     * @param maxAmbiguity how many places in the content model a child may
     *        be matched at before the model is given up on, or zero for any
     */
    public ContentModelValidator(ElementDeclaration elementDecl, int maxAmbiguity) {
        this.elementDecl = elementDecl;
        this.match = elementDecl.contentType == ElementDeclaration.ContentType.ELEMENT
                && elementDecl.contentModel != null
                ? elementDecl.automaton().new Match(maxAmbiguity) : null;
    }

    /** Whether the content model leaves too much open to be matched. */
    boolean isTooAmbiguous() {
        return match != null && match.isTooAmbiguous();
    }
    
    /**
     * Records that text content was encountered.
     * 
     * @param text the text content
     * @param isWhitespaceOnly true if the text contains only whitespace
     * @return error message if validation fails, null if valid
     */
    public String addTextContent(String text, boolean isWhitespaceOnly) {
        if (isWhitespaceOnly) {
            // Whitespace is always allowed (will be ignored in element content)
            return null;
        }
        
        switch (elementDecl.contentType) {
            case EMPTY:
                return "Element '" + elementDecl.name + "' declared EMPTY but has text content";
                
            case ELEMENT:
                return "Element '" + elementDecl.name + "' has element-only content but contains text";
                
            case ANY:
            case MIXED:
                // Text is allowed
                return null;
                
            default:
                return "Unknown content type";
        }
    }
    
    /**
     * Records that a CDATA section was encountered. It is character data,
     * and not the white space (production S) that element content allows,
     * however little it holds, so it is valid only where text is.
     *
     * @return error message if validation fails, null if valid
     */
    public String addCDATASection() {
        switch (elementDecl.contentType) {
            case EMPTY:
                return "Element '" + elementDecl.name + "' declared EMPTY but has a CDATA section";

            case ELEMENT:
                return "Element '" + elementDecl.name
                        + "' has element-only content but contains a CDATA section "
                        + "(which is not white space, even if it holds only that)";

            default:
                return null;
        }
    }

    /**
     * Records that a child element was encountered.
     * 
     * @param childName the name of the child element
     * @return error message if validation fails, null if valid
     */
    public String addChildElement(String childName) {
        switch (elementDecl.contentType) {
            case EMPTY:
                return "Element '" + elementDecl.name + "' declared EMPTY but has child element '" + childName + "'";
                
            case ANY:
                // Any children allowed
                return null;
                
            case MIXED:
                // Check if child is allowed in mixed content
                return validateMixedContent(childName);
                
            case ELEMENT:
                // Reported when the element closes
                matchChild(childName);
                return null;
                
            default:
                return "Unknown content type";
        }
    }
    
    /**
     * Validates that the content is complete (called when element closes).
     * 
     * @return error message if validation fails, null if valid
     */
    public String validate() {
        switch (elementDecl.contentType) {
            case EMPTY:
                // Already validated - no children or text allowed
                return null;
                
            case ANY:
                // Any content allowed
                return null;
                
            case MIXED:
                // Already validated during addChildElement
                return null;
                
            case ELEMENT:
                // Validate element content structure
                return validateElementContent();
                
            default:
                return "Unknown content type";
        }
    }
    
    /**
     * Validates mixed content - checks if child element is allowed.
     */
    private String validateMixedContent(String childName) {
        ContentModel model = elementDecl.contentModel;
        if (model == null || model.children == null) {
            return null; // (#PCDATA)* allows any or no children
        }
        
        // Mixed content: (#PCDATA | elem1 | elem2 | ...)*
        // Check if childName is in the list of allowed elements
        if (model.namesElement(childName)) {
            return null;
        }

        // Name some of the allowed elements in the error message: naming
        // all of a long list for each child would cost as their product
        StringBuilder allowed = new StringBuilder();
        int named = 0;
        int more = 0;
        for (ContentModel child : model.children) {
            if (child.type == NodeType.ELEMENT) {
                if (named == ALLOWED_NAMED) {
                    more++;
                    continue;
                }
                if (named++ > 0) {
                    allowed.append(", ");
                }
                allowed.append(child.elementName);
            }
        }
        if (more > 0) {
            allowed.append(" and ").append(more).append(" more");
        }

        return "Element '" + childName + "' not allowed in content of '" + elementDecl.name + 
               "'. Allowed: " + allowed;
    }

    /** How many allowed elements an error message names. */
    private static final int ALLOWED_NAMED = 10;
    
    private void matchChild(String childName) {
        if (mismatch != null) {
            return;
        }
        if (match == null) {
            mismatch = "Element '" + elementDecl.name + "' should have no children";
        } else if (!match.accept(childName)) {
            mismatch = "Content of element '" + elementDecl.name + "' does not match content model. '"
                    + childName + "' is not allowed "
                    + (lastChild == null ? "first." : "after '" + lastChild + "'.");
        } else {
            lastChild = childName;
        }
    }

    /**
     * Validates element content structure.
     */
    private String validateElementContent() {
        if (mismatch == null && match != null && !match.isComplete()) {
            return "Content of element '" + elementDecl.name + "' does not match content model. "
                    + (lastChild == null ? "It has no child elements."
                            : "It ends too soon, after '" + lastChild + "'.");
        }
        return mismatch;
    }
}
