/*
 * AccessPolicy.java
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

package org.bluezoo.gonzalez.transform.runtime;

import java.net.MalformedURLException;
import java.net.URL;

/**
 * The restrictions on a stylesheet, both while it is compiled and while it
 * runs: what it may reach outside itself, and how deeply the JSON it parses
 * may nest. A policy is taken from the transformer factory's settings when
 * the stylesheet is compiled.
 *
 * <p>Each of the protocol lists is as for the JAXP
 * {@code accessExternalStylesheet} property: comma-separated protocol names,
 * {@code "all"}, or the empty string for none.
 */
public final class AccessPolicy {

    /**
     * Default limit on how deeply the arrays and objects given to
     * {@code parse-json()} may nest. Each level is a level of recursion,
     * in the parser and in what is done with its result.
     */
    public static final int DEFAULT_MAX_JSON_DEPTH = 256;

    /** Allows nothing. The policy where none has been given. */
    public static final AccessPolicy NONE = new AccessPolicy("", "", "", false);

    private final String readProtocols;
    private final String dtdProtocols;
    private final String outputProtocols;
    private final boolean environment;
    private final int maxJsonDepth;

    /**
     * Creates a policy.
     *
     * @param readProtocols protocols by which stylesheets, documents, text
     *        and schemas may be read
     * @param dtdProtocols protocols by which DTDs may be read
     * @param outputProtocols protocols to which result documents may be
     *        written
     * @param environment whether environment variables are visible
     */
    public AccessPolicy(String readProtocols, String dtdProtocols,
            String outputProtocols, boolean environment) {
        this(readProtocols, dtdProtocols, outputProtocols, environment,
            DEFAULT_MAX_JSON_DEPTH);
    }

    /**
     * Creates a policy with a limit on the nesting of JSON.
     *
     * @param readProtocols protocols by which stylesheets, documents, text
     *        and schemas may be read
     * @param dtdProtocols protocols by which DTDs may be read
     * @param outputProtocols protocols to which result documents may be
     *        written
     * @param environment whether environment variables are visible
     * @param maxJsonDepth how deeply JSON may nest; zero or less for no
     *        limit
     */
    public AccessPolicy(String readProtocols, String dtdProtocols,
            String outputProtocols, boolean environment, int maxJsonDepth) {
        this.maxJsonDepth = maxJsonDepth;
        this.readProtocols = (readProtocols != null) ? readProtocols : "";
        this.dtdProtocols = (dtdProtocols != null) ? dtdProtocols : "";
        this.outputProtocols = (outputProtocols != null) ? outputProtocols : "";
        this.environment = environment;
    }

    /**
     * Returns the protocols by which resources may be read.
     *
     * @return the protocol list
     */
    public String getReadProtocols() {
        return readProtocols;
    }

    /**
     * Returns the protocols by which DTDs may be read.
     *
     * @return the protocol list
     */
    public String getDTDProtocols() {
        return dtdProtocols;
    }

    /**
     * Returns the protocols to which result documents may be written.
     *
     * @return the protocol list
     */
    public String getOutputProtocols() {
        return outputProtocols;
    }

    /**
     * Indicates whether environment variables are visible.
     *
     * @return true if they are
     */
    public boolean allowsEnvironment() {
        return environment;
    }

    /**
     * Returns how deeply the JSON given to {@code parse-json()} may nest.
     *
     * @return the limit; zero or less means no limit
     */
    public int getMaxJsonDepth() {
        return maxJsonDepth;
    }

    /**
     * Indicates whether a resource may be read. A URI or path without a
     * scheme names a file.
     *
     * @param uri the URI or path that is to be opened
     * @return true if it may be read
     */
    public boolean allowsRead(String uri) {
        return isAllowed(uri, readProtocols);
    }

    /**
     * Indicates whether result documents may be written to files.
     *
     * @return true if they may
     */
    public boolean allowsFileWrite() {
        return lists(outputProtocols, "file");
    }

    /**
     * Returns the message for a refused read.
     *
     * @param uri the URI or path that was refused
     * @return the message
     */
    public static String readDenied(String uri) {
        return "Access to '" + protocolOf(uri)
            + "' denied by the accessExternalStylesheet property: " + uri;
    }

    /**
     * Returns the message for a refused result document.
     *
     * @param uri the URI that was refused
     * @return the message
     */
    public static String writeDenied(String uri) {
        return "Access to write a result document denied by the "
            + "access-external-output property: " + uri;
    }

    /**
     * Indicates whether the protocol of a URI or path is in a protocol list.
     *
     * @param uri the URI or path
     * @param protocols the protocol list
     * @return true if it is
     */
    public static boolean isAllowed(String uri, String protocols) {
        if (uri == null) {
            return false;
        }
        return lists(protocols, protocolOf(uri));
    }

    private static boolean lists(String protocols, String protocol) {
        if (protocols == null || protocols.isEmpty()) {
            return false;
        }
        if ("all".equals(protocols)) {
            return true;
        }
        int start = 0;
        int length = protocols.length();
        while (start < length) {
            int comma = protocols.indexOf(',', start);
            if (comma < 0) {
                comma = length;
            }
            if (protocol.equalsIgnoreCase(protocols.substring(start, comma).trim())) {
                return true;
            }
            start = comma + 1;
        }
        return false;
    }

    /**
     * The protocol that opening this string would use. It is found the way
     * it is opened, by {@link URL}, which ignores leading space and a
     * {@code url:} prefix.
     */
    private static String protocolOf(String uri) {
        try {
            return new URL(uri).getProtocol();
        } catch (MalformedURLException e) {
            int colon = uri.indexOf(':');
            // a single letter before the colon is a drive, not a scheme
            if (colon > 1 && isScheme(uri, colon)) {
                return uri.substring(0, colon);
            }
            return "file";
        }
    }

    private static boolean isScheme(String uri, int end) {
        for (int i = 0; i < end; i++) {
            char c = uri.charAt(i);
            boolean letter = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
            boolean other = (c >= '0' && c <= '9') || c == '+' || c == '-' || c == '.';
            if (!letter && (i == 0 || !other)) {
                return false;
            }
        }
        return true;
    }

}
