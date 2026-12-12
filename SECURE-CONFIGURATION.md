# Secure Configuration and Limits

Gonzalez is **secure by default**. External entity processing and external DTD
loading are disabled out of the box, protecting against XXE (XML External
Entity) attacks, SSRF, and entity expansion bombs.

This document describes the defaults, how to relax them, and the limits that
bound what the parser holds. It is part of the [Gonzalez documentation](README.md).
To report a vulnerability, see [SECURITY.md](SECURITY.md).

## Default Security Settings

| Setting | Default | Effect |
|---------|---------|--------|
| `external-general-entities` | `false` | External general entities are not resolved |
| `external-parameter-entities` | `false` | External DTD subsets are not loaded |
| `accessExternalDTD` | `""` (none) | No protocols allowed for external DTD access |
| Entity expansion limit | 64,000 | Protects against billion-laughs entity bombs |
| Total entity size limit | 50,000,000 | Protects against repeated expansion of a large entity |
| Attribute default threshold | 10,000,000 | Protects against attribute defaults multiplying a small document |
| Element depth limit | 1,000 | Bounds the stack of open elements |
| Name length limit | 4,096 | Bounds what is held while a name is still arriving |
| Attributes per element limit | 10,000 | Bounds the names remembered to detect duplicates |

## Enabling External Entities

If you need to process documents with external DTDs or entity references, you
must explicitly opt in to both the feature flags **and** the allowed protocols:

```java
Parser parser = new Parser();

// Enable external entity processing
parser.setFeature("http://xml.org/sax/features/external-general-entities", true);
parser.setFeature("http://xml.org/sax/features/external-parameter-entities", true);

// Allow specific protocols (required even when entities are enabled)
parser.setProperty("http://javax.xml.XMLConstants/property/accessExternalDTD", "file");
```

The `accessExternalDTD` property accepts:
- `""` -- no protocols allowed (default)
- `"all"` -- all protocols allowed
- Comma-separated list -- e.g. `"file"`, `"file,http,https"`

## JAXP Secure Processing

Gonzalez recognizes the standard JAXP `FEATURE_SECURE_PROCESSING` feature.
Setting it to `false` enables external entities and sets `accessExternalDTD`
to `"all"`:

```java
// Via SAXParserFactory
SAXParserFactory factory = new GonzalezSAXParserFactory();
factory.setFeature("http://javax.xml.XMLConstants/feature/secure-processing", false);
SAXParser parser = factory.newSAXParser();
```

## XSLT Transformer Security

The transformer factory also enforces secure defaults. A stylesheet may reach
nothing outside itself, either while it is compiled or while it runs:

| Setting | Default | Governs |
|---------|---------|---------|
| `accessExternalStylesheet` | `""` (none) | `xsl:include` and `xsl:import`; `document()`, `doc()`, `unparsed-text()` and their companions; `xsl:source-document`, `xsl:stream` and `xsl:merge`; the `stylesheet-location` of `fn:transform`; imported schemas and serialisation parameter documents |
| `accessExternalDTD` | `""` (none) | DTDs and external entities of source documents and stylesheets |
| `access-external-output` | `""` (none) | The files `xsl:result-document` may write |
| Environment variables | hidden | `environment-variable()` and `available-environment-variables()` |

The first two are the JAXP properties, in the namespace
`http://javax.xml.XMLConstants/property/`. The third is
`http://www.nongnu.org/gonzalez/properties/access-external-output`. Each takes
a list of protocols, as `accessExternalDTD` does above. A plain path counts as
`file`. Allow only what your stylesheets need:

```java
GonzalezTransformerFactory factory = new GonzalezTransformerFactory();
factory.setAttribute("http://javax.xml.XMLConstants/property/accessExternalStylesheet", "file");
factory.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "file");
factory.setAttribute("http://www.nongnu.org/gonzalez/properties/access-external-output", "file");
```

A setting allows a protocol, not a place: with `file` allowed, a stylesheet can
read, or write, any file that the process can. Do not allow it for a
stylesheet you do not trust, and take care where a trusted stylesheet builds a
URI from its input. The settings are those of the factory at the time the
stylesheet is compiled.

Setting `FEATURE_SECURE_PROCESSING` to `false` allows all protocols for each
of the three, and makes environment variables visible. It is the only way to
do the last.

`document('')` reads the stylesheet's own file, so it needs `file` too.

## Entity Expansion Limit

The default limit of 64,000 entity expansions matches the JDK default and
protects against entity expansion attacks (billion laughs). To adjust:

```java
parser.setProperty("http://www.nongnu.org/gonzalez/properties/entity-expansion-limit", 100000);
```

Set to `0` to disable the limit (not recommended for untrusted input).

The count says nothing about size: a few thousand references to one large
entity can expand to gigabytes. The total size of all replacement text
expanded in a document, nested expansions included, is therefore limited too,
to 50,000,000 characters by default. Adjust it with
`XMLParser.setTotalEntitySizeLimit` or the `jdk.xml.totalEntitySizeLimit`
property; zero removes the limit.

A DTD can also multiply a document without any entity, by giving every element
long or numerous default attributes. The names and values supplied by default
may come to 10,000,000 characters, and beyond that to twenty times what has
been read of the document, so that a large document may be given as much as its
size warrants. Adjust the first figure with
`XMLParser.setAttributeDefaultThreshold` or the property
`http://www.nongnu.org/gonzalez/properties/attribute-default-threshold`; zero
removes the limit.

Where documents have no business carrying a DTD, refusing one with
`disallow-doctype-decl` is safer than any of these limits.

## Nesting Limits

Some of what the parser reads it follows by recursion, and input nested deeply
enough would exhaust the stack of the calling thread, which surfaces as a
`StackOverflowError` rather than a `SAXException`. Two limits prevent that:

| Property, under `http://www.nongnu.org/gonzalez/properties/` | Default | Limits |
|---|---|---|
| `max-entity-depth` | 64 | Entities referring to entities, general or parameter |
| `max-declaration-depth` | 256 | Nested groups in a content model, and nested conditional sections |

Raise them only for documents you trust, or on threads given a larger stack.
They are also `XMLParser.setMaxEntityDepth` and `setMaxDeclarationDepth`.

A third limit applies only when validating. XML requires a content model to be
deterministic, so that each child element can be matched at just one place in
it. A model that is not is still matched correctly, but each child costs more
the more places are left open, so `max-content-model-ambiguity` (64 by
default, `XMLParser.setMaxContentModelAmbiguity`) rejects a document that
leaves more than that many.

In XSLT, `parse-json()` accepts arrays and objects nested up to 256 deep. That
is the factory attribute
`http://www.nongnu.org/gonzalez/properties/max-json-depth`, an `Integer` or
numeric `String`; zero removes the limit.

The transformer processes a document tree by recursion too, and no limit of
its own covers that. A stylesheet that walks an untrusted document can exhaust
a small stack well within the default element depth of 1000. Either run the
transformation on a thread with a larger stack, or pass the document in a
`SAXSource` with a parser whose `jdk.xml.maxElementDepth` is lower.

XSLT recursion has no fixed limit: templates, functions and the expressions of
a stylesheet can nest as deeply as the stack of the calling thread allows,
which also bounds how deep a document a recursive template can walk. Beyond
that, compiling or transforming fails with a `TransformerException` (or, on the
SAX interfaces, a `SAXException`) rather than a `StackOverflowError`. To go
deeper, give the thread a larger stack with `-Xss` or the `stackSize` argument
of `Thread`. A stylesheet that recurses without end runs until the stack is
full, so do not run untrusted stylesheets on threads with very large stacks.

## Structural Limits

Text, attribute values, comments and processing instruction data are passed
on in pieces and never held, so their size costs the parser nothing. What it
must remember while it reads is bounded by three further limits. A document
that exceeds one is rejected with a fatal error at the point where it does so:

| Limit | `XMLParser` setter | SAX property | Default |
|-------|--------------------|--------------|---------|
| Element nesting depth | `setMaxElementDepth` | `jdk.xml.maxElementDepth` | 1,000 |
| Length of a name, in characters | `setMaxNameLength` | `jdk.xml.maxXMLNameLimit` | 4,096 |
| Attributes of one element | `setMaxAttributesPerElement` | `jdk.xml.elementAttributeLimit` | 10,000 |

```java
// Native parser
XMLParser parser = new XMLParser();
parser.setMaxElementDepth(200);

// SAX: the JDK's property names, with an Integer or a numeric String
Parser reader = new Parser();
reader.setProperty("jdk.xml.maxElementDepth", 200);
```

The SAX properties are the JDK's own names for these limits, so configuration
written for the JDK parser carries over; `jdk.xml.entityExpansionLimit` is
accepted for the entity expansion limit in the same way, as are the older
`http://www.oracle.com/xml/jaxp/properties/` forms of all of them. The defaults
are Gonzalez's own and do not follow the JDK in use, and the `jdk.xml` system
properties are not read. The name length limit covers element and attribute
names, processing instruction targets and references, but not names inside a
DTD. With namespace processing enabled it also covers the namespace name in a
namespace declaration, the one attribute value that is reported whole and so
has to be held. Zero or a negative value disables a limit.

## Buffer Sizes

What a parser allocates is yours to size. The buffer you pass to
`receive(ByteBuffer)` is your own, so its size is your choice. The buffers the
parser allocates itself are allocated once, at the sizes below, and kept by
`reset()`, so a parser used for many documents allocates none of them after
the first. Each has a default that suits most uses:

| Buffer | `XMLParser` setter | SAX property | Default |
|--------|--------------------|--------------|---------|
| Bytes decoded into characters | `setDecodeBufferSize` | `decode-buffer-size` | 16,384 characters (32 KB) |
| Scan buffer | `setScanBufferSize` | `scan-buffer-size` | 8,192 characters (16 KB) |
| Table of interned names | `setNameTableSize` | `name-table-size` | 512 entries (about 16 KB) |
| Read buffer of `parse(InputStream)` and `parse(ReadableByteChannel)` | `setInputBufferSize` | `input-buffer-size` | 32,768 bytes |

The SAX properties are in the namespace
`http://www.nongnu.org/gonzalez/properties/` and take an Integer or a numeric
String. A parser with the defaults holds about 70 KB, and a further 32 KB if
it is asked to `parse` a stream.

```java
XMLParser parser = new XMLParser();
parser.setDecodeBufferSize(4096);    // where memory is dear and parsers are many
parser.setNameTableSize(64);         // a vocabulary of a few dozen names
```

Input is decoded and scanned in pieces of the size of the decode buffer, so
a smaller buffer makes no difference to what is reported, only to how many
pieces there are. A larger one is no faster, as a piece that fits in the
processor's first-level cache is scanned from there; a much smaller one is
slower on a document with a large DTD, as a declaration that the scanner needs
all of is tried again for each piece that does not end it. The scan
buffer holds the data the parser was last given and any one name or declaration
still arriving when that ended; a document that needs more (a name as long as
the name length limit allows, or a large declaration in a DTD) makes it grow
for that document, and it is put back to the size set when the document is
done. The name table is the same size whatever the document: one with more
distinct names than it has room for is parsed correctly, the names it has no
room for being made afresh each time they occur.

A change to a size takes effect with the next document. The smallest sizes
allowed are 256 characters for the scan buffer, 16 characters for the decode
buffer, 16 entries for the name table and 16 bytes for the read buffer; a
smaller one is refused.

A parser that is made for one document and discarded allocates these buffers
for that document. To parse many documents, keep the parser and call `reset()`
between them.
