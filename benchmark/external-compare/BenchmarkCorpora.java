/*
 * BenchmarkCorpora.java
 *
 * Deterministic generators for benchmark inputs whose byte encoding or large
 * internal DTD makes them awkward to keep as hand-edited resource files.
 */
package org.bluezoo.gonzalez;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

final class BenchmarkCorpora {

    private static final int JAPANESE_ARTICLES = 4000;
    private static final int XHTML_ARTICLES = 1500;

    private BenchmarkCorpora() {
    }

    /**
     * The UTF-16 and EUC-JP inputs have the same logical document shape and
     * Japanese content, so their results primarily expose decoder differences.
     * UTF-16LE includes the BOM required by XML's encoding autodetection rules.
     */
    static byte[] japaneseUtf16() throws CharacterCodingException {
        byte[] body = encode(japaneseDocument("UTF-16"), StandardCharsets.UTF_16LE);
        ByteArrayOutputStream out = new ByteArrayOutputStream(body.length + 2);
        out.write(0xFF);
        out.write(0xFE);
        out.write(body, 0, body.length);
        return out.toByteArray();
    }

    static byte[] japaneseEucJp() throws CharacterCodingException {
        return encode(japaneseDocument("EUC-JP"), Charset.forName("EUC-JP"));
    }

    private static String japaneseDocument(String encoding) {
        StringBuilder xml = new StringBuilder(700000);
        xml.append("<?xml version=\"1.0\" encoding=\"").append(encoding).append("\"?>\n");
        xml.append("<\u8A18\u4E8B\u4E00\u89A7 \u767A\u884C\u8005=\"\u9752\u7A7A\u51FA\u7248\">\n");
        for (int i = 0; i < JAPANESE_ARTICLES; i++) {
            xml.append("  <\u8A18\u4E8B \u756A\u53F7=\"").append(i).append("\" \u5206\u985E=\"\u6280\u8853\">\n");
            xml.append("    <\u8868\u984C>\u65E5\u672C\u8A9E\u6587\u66F8\u306E\u89E3\u6790\u6027\u80FD\u3092\u6E2C\u5B9A\u3059\u308B\u8A18\u4E8B ").append(i).append("</\u8868\u984C>\n");
            xml.append("    <\u6982\u8981>\u3053\u306E\u8CC7\u6599\u306F\u6587\u5B57\u30B3\u30FC\u30C9\u5909\u63DB\u3068\u69CB\u6587\u89E3\u6790\u306E\u901F\u5EA6\u3092\u516C\u5E73\u306B\u6BD4\u8F03\u3057\u307E\u3059\u3002</\u6982\u8981>\n");
            xml.append("    <\u672C\u6587>\u6771\u4EAC\u3068\u5927\u962A\u306E\u958B\u767A\u8005\u304C\u3001\u5927\u898F\u6A21\u306A\u60C5\u5831\u4EA4\u63DB\u6587\u66F8\u3092\u7D99\u7D9A\u3057\u3066\u51E6\u7406\u3057\u307E\u3059\u3002")
                    .append("\u8981\u7D20\u540D\u3001\u5C5E\u6027\u5024\u3001\u6587\u7AE0\u306B\u306F\u65E5\u672C\u8A9E\u3092\u4F7F\u3044\u3001\u5B9F\u969B\u306E\u696D\u52D9\u30C7\u30FC\u30BF\u306B\u8FD1\u3044\u8CA0\u8377\u3092\u4F5C\u308A\u307E\u3059\u3002</\u672C\u6587>\n");
            xml.append("  </\u8A18\u4E8B>\n");
        }
        xml.append("</\u8A18\u4E8B\u4E00\u89A7>\n");
        return xml.toString();
    }

    /**
     * A self-contained XHTML-shaped document. Its internal subset declares the
     * structural, text, list, table and form vocabulary used by the body,
     * common attributes, and several character entities. There is deliberately
     * no PUBLIC or SYSTEM identifier, so no benchmark path can fetch a subset.
     */
    static byte[] xhtmlInternalSubset() {
        StringBuilder xml = new StringBuilder(1000000);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<!DOCTYPE html [\n");
        xml.append("  <!ENTITY nbsp \"&#160;\">\n");
        xml.append("  <!ENTITY copy \"&#169;\">\n");
        xml.append("  <!ENTITY mdash \"&#8212;\">\n");
        xml.append("  <!ELEMENT html (head, body)>\n");
        xml.append("  <!ATTLIST html id ID #IMPLIED class CDATA #IMPLIED title CDATA #IMPLIED ")
                .append("xmlns CDATA #IMPLIED xml:lang NMTOKEN #IMPLIED>\n");
        xml.append("  <!ELEMENT head (title, meta*, style?)>\n");
        appendCoreAttlist(xml, "head");
        xml.append("  <!ELEMENT title (#PCDATA)>\n");
        xml.append("  <!ELEMENT meta EMPTY>\n");
        appendCoreAttlist(xml, "meta", "name CDATA #IMPLIED content CDATA #REQUIRED");
        xml.append("  <!ELEMENT style (#PCDATA)>\n");
        appendCoreAttlist(xml, "style", "type CDATA #REQUIRED");
        xml.append("  <!ELEMENT body (header, main, footer)>\n");
        appendCoreAttlist(xml, "body");
        xml.append("  <!ELEMENT header (h1, p)>\n");
        appendCoreAttlist(xml, "header");
        xml.append("  <!ELEMENT main (article+)>\n");
        appendCoreAttlist(xml, "main");
        xml.append("  <!ELEMENT article (h2, p+, ul, table, form)>\n");
        appendCoreAttlist(xml, "article");
        appendInlineElement(xml, "h1");
        appendInlineElement(xml, "h2");
        appendInlineElement(xml, "p");
        appendInlineElement(xml, "span");
        appendInlineElement(xml, "strong");
        appendInlineElement(xml, "em");
        appendInlineElement(xml, "code");
        appendInlineElement(xml, "a", "href CDATA #REQUIRED");
        xml.append("  <!ELEMENT br EMPTY>\n");
        xml.append("  <!ELEMENT img EMPTY>\n");
        appendCoreAttlist(xml, "img", "src CDATA #REQUIRED alt CDATA #REQUIRED");
        xml.append("  <!ELEMENT ul (li+)>\n");
        appendCoreAttlist(xml, "ul");
        appendInlineElement(xml, "li");
        xml.append("  <!ELEMENT table (caption?, thead, tbody)>\n");
        appendCoreAttlist(xml, "table");
        appendInlineElement(xml, "caption");
        xml.append("  <!ELEMENT thead (tr+)>\n");
        xml.append("  <!ELEMENT tbody (tr+)>\n");
        xml.append("  <!ELEMENT tr (th | td)+>\n");
        appendInlineElement(xml, "th", "scope (row | col) #IMPLIED");
        appendInlineElement(xml, "td");
        xml.append("  <!ELEMENT form (label, input, button)>\n");
        appendCoreAttlist(xml, "form", "action CDATA #REQUIRED method (get | post) \"get\"");
        appendInlineElement(xml, "label", "for IDREF #IMPLIED");
        xml.append("  <!ELEMENT input EMPTY>\n");
        appendCoreAttlist(xml, "input", "name CDATA #REQUIRED type CDATA \"text\"");
        appendInlineElement(xml, "button", "type CDATA \"submit\"");
        xml.append("  <!ELEMENT footer (p)>\n");
        appendCoreAttlist(xml, "footer");
        xml.append("]>\n");
        xml.append("<html xmlns=\"http://www.w3.org/1999/xhtml\" xml:lang=\"en\">\n");
        xml.append("<head><title>Parser benchmark publication</title>");
        xml.append("<meta name=\"description\" content=\"A substantial XHTML-shaped benchmark\"/>");
        xml.append("<style type=\"text/css\">article { margin: 1em; }</style></head>\n");
        xml.append("<body><header><h1>XML parser field notes</h1>");
        xml.append("<p>Self-contained XHTML with a parsed internal subset.</p></header><main>\n");
        for (int i = 0; i < XHTML_ARTICLES; i++) {
            xml.append("<article id=\"article-").append(i).append("\" class=\"benchmark-entry\">");
            xml.append("<h2>Report ").append(i).append(" \u2014 streaming XML</h2>");
            xml.append("<p>A substantial document exercises <strong>elements</strong>, ")
                    .append("<em>attributes</em>, declared character entities, and ")
                    .append("<a href=\"/reports/").append(i).append("\">namespace-aware names</a>.</p>");
            xml.append("<p>The parser processes the same in-memory bytes repeatedly while callbacks ")
                    .append("are delivered to an empty consumer.</p>");
            xml.append("<ul><li>Decoder and tokenizer work</li><li>DTD declaration processing</li>")
                    .append("<li><code>Attributes2</code> assembly</li></ul>");
            xml.append("<table><caption>Sample ").append(i).append("</caption><thead><tr>")
                    .append("<th scope=\"col\">Metric</th><th scope=\"col\">Value</th></tr></thead>")
                    .append("<tbody><tr><td>Sequence</td><td>").append(i).append("</td></tr></tbody></table>");
            xml.append("<form action=\"/search\" method=\"get\"><label for=\"query-").append(i)
                    .append("\">Query</label><input id=\"query-").append(i)
                    .append("\" name=\"q\"/><button type=\"submit\">Search</button></form>");
            xml.append("</article>\n");
        }
        xml.append("</main><footer><p>Copyright \u00A9 XML benchmark project.</p></footer></body></html>\n");
        return xml.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void appendInlineElement(StringBuilder xml, String name) {
        appendInlineElement(xml, name, null);
    }

    private static void appendInlineElement(StringBuilder xml, String name, String extraAttributes) {
        xml.append("  <!ELEMENT ").append(name)
                .append(" (#PCDATA | span | strong | em | code | a | br | img)*>\n");
        appendCoreAttlist(xml, name, extraAttributes);
    }

    private static void appendCoreAttlist(StringBuilder xml, String name) {
        appendCoreAttlist(xml, name, null);
    }

    private static void appendCoreAttlist(StringBuilder xml, String name, String extraAttributes) {
        xml.append("  <!ATTLIST ").append(name)
                .append(" id ID #IMPLIED class CDATA #IMPLIED title CDATA #IMPLIED");
        if (extraAttributes != null) {
            xml.append(' ').append(extraAttributes);
        }
        xml.append(">\n");
    }

    private static byte[] encode(String text, Charset charset) throws CharacterCodingException {
        CharsetEncoder encoder = charset.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        ByteBuffer encoded = encoder.encode(java.nio.CharBuffer.wrap(text));
        byte[] bytes = new byte[encoded.remaining()];
        encoded.get(bytes);
        return bytes;
    }
}
