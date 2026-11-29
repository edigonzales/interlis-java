package guru.interlis.validation;

import guru.interlis.model.CollectionKind;
import guru.interlis.model.LanguageVersion;
import guru.interlis.model.QualifiedName;
import guru.interlis.model.SymbolRef;
import guru.interlis.transfer.TransferGeometry.*;
import guru.interlis.transfer.TransferIdentity.*;
import guru.interlis.source.SourceId;
import guru.interlis.transfer.TransferEvent;
import guru.interlis.transfer.TransferIdentity;
import guru.interlis.transfer.TransferObject;
import guru.interlis.transfer.TransferReader;
import guru.interlis.transfer.TransferValue;
import guru.interlis.transfer.TransferValue.*;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Internal byte representation of a neutral value within one bound store. */
final class StoredValueCodec {
    private static final int VALUE = 0, LINK = 1, INPUT = 2, BASKET = 3, OBJECT = 4, PAYLOAD = 5;
    private static final int STRUCTURED_TAG = 10;
    private static final int INVALID_TAG = 20;
    private static final int INVALID_REFERENCE_TAG = 21;
    private static final int INVALID_ORDER_REFERENCE_TAG = 22;
    private static final int INVALID_GEOMETRY_TAG = 23;
    private static final InputRole[] INPUT_ROLES = InputRole.values();
    private static final TransferReader.XtfEncoding[] XTF_ENCODINGS = TransferReader.XtfEncoding.values();
    private static final LanguageVersion[] LANGUAGE_VERSIONS = LanguageVersion.values();
    private static final TransferEvent.BasketKind[] BASKET_KINDS = TransferEvent.BasketKind.values();
    private static final TransferEvent.Consistency[] CONSISTENCIES = TransferEvent.Consistency.values();
    private static final IdOrigin[] ID_ORIGINS = IdOrigin.values();
    private static final CollectionKind[] COLLECTION_KINDS = CollectionKind.values();
    private static final InvalidGeometry.Kind[] GEOMETRY_STEPS = InvalidGeometry.Kind.values();
    private static final RadiusConvention[] RADIUS_CONVENTIONS = RadiusConvention.values();
    private static final int STATE_MASK = 3;
    private static final int FULL = 0, PROJECTED = 1, HEADER_ONLY = 2;
    private static final int HAS_TID = 1 << 2;
    private static final int SYNTHETIC_TID = 1 << 3;
    private static final int HAS_OID = 1 << 4;
    private static final int HAS_ORIGINAL_BASKET = 1 << 5;
    private static final int SOURCE_SHIFT = 6;
    private static final int NO_SOURCE = 0, INPUT_SOURCE = 1, INLINE_SOURCE = 2;
    private static final int CONSISTENCY_SHIFT = 8;
    private static final int HEADER_FLAGS = (1 << 10) - 1;
    private static final int HEADER_PREFIX = 2 * Long.BYTES + Integer.BYTES + Short.BYTES;
    static final int MAX_DEPTH = 128;
    private final ValidationPlan plan;
    private final int maxBytes;

    StoredValueCodec(ValidationPlan plan, int maxBytes) {
        this.plan = plan;
        if (maxBytes < 1) {
            throw new IllegalArgumentException("Value byte limit must be positive");
        }
        this.maxBytes = maxBytes;
    }

    byte[] encode(TransferValue value) {
        return encodeRecord(VALUE, out -> write(out, value, 0));
    }

    byte[] encodeLink(RelationProjector.Link link) {
        return encodeRecord(LINK, out -> {
            out.writeLong(link.source().ordinal());
            symbol(out, link.association());
            optional(out, link.embeddedField(), field -> symbol(out, field));
            list(out, link.endpoints(), endpoint -> {
                symbol(out, endpoint.role());
                optional(out, endpoint.supplied(), value -> write(out, value, 0));
                optional(out, endpoint.implicitTarget(), target -> out.writeLong(target.ordinal()));
            });
        });
    }

    RelationProjector.Link decodeLink(byte[] bytes) {
        return decodeRecord(LINK, bytes, in -> {
            var source = new ObjectHandle(in.readLong());
            var association = symbol(in);
            var field = optional(in, () -> symbol(in));
            var endpoints = list(in, () -> new RelationProjector.Endpoint(symbol(in),
                    optional(in, () -> read(in, 0)),
                    optional(in, () -> new ObjectHandle(in.readLong()))));
            return new RelationProjector.Link(source, association, field, endpoints);
        });
    }

    byte[] encodeInput(InputDescriptor input, TransferEvent.StartTransfer header,
                       java.util.Map<String, QualifiedName> namespaces, Optional<TransferReader.XtfEncoding> xtfEncoding) {
        return encodeRecord(INPUT, out -> {
            out.writeText(input.id().value());
            out.writeByte(input.role().ordinal());
            optional(out, header.source(), source -> out.writeText(source.value()));
            optional(out, header.sender(), sender -> out.writeText(sender));
            optional(out, header.comment(), comment -> out.writeText(comment));
            optional(out, xtfEncoding, encoding -> out.writeByte(encoding.ordinal()));
            out.writeInt(namespaces.size());
            for (var entry : new java.util.TreeMap<>(namespaces).entrySet()) {
                out.writeText(entry.getKey());
                list(out, entry.getValue().segments(), segment -> out.writeText(segment));
            }
            list(out, header.models(), model -> {
                symbol(out, model.model());
                out.writeByte(model.languageVersion().ordinal());
                optional(out, model.modelVersion(), version -> out.writeText(version));
                optional(out, model.issuer(), issuer -> out.writeText(issuer));
            });
        });
    }

    StoredInput decodeInput(byte[] bytes) {
        return decodeRecord(INPUT, bytes, in -> {
            var input = new InputDescriptor(new InputId(in.readText()), enumValue(in, INPUT_ROLES));
            var source = optional(in, () -> new SourceId(in.readText()));
            var sender = optional(in, in::readText);
            var comment = optional(in, in::readText);
            var xtfEncoding = optional(in, () -> enumValue(in, XTF_ENCODINGS));
            var namespaces = new LinkedHashMap<String, QualifiedName>();
            for (int n = length(in); n > 0; n--) {
                putUnique(namespaces, in.readText(), new QualifiedName(list(in, in::readText)));
            }
            var models = list(in, () -> new TransferEvent.ModelDeclaration(symbol(in),
                    enumValue(in, LANGUAGE_VERSIONS), optional(in, in::readText),
                    optional(in, in::readText)));
            return new StoredInput(input, new TransferEvent.StartTransfer(source, sender, comment, models),
                    java.util.Map.copyOf(namespaces), xtfEncoding);
        });
    }

    record StoredInput(InputDescriptor descriptor, TransferEvent.StartTransfer header,
                       java.util.Map<String, QualifiedName> namespaces,
                       Optional<TransferReader.XtfEncoding> xtfEncoding) { }

    byte[] encodeBasket(long input, TransferEvent.StartBasket start) {
        return encodeRecord(BASKET, out -> {
            out.writeLong(input);
            basket(out, start.id());
            symbol(out, start.topic());
            list(out, start.additionalTopics(), topic -> symbol(out, topic));
            out.writeByte(start.kind().ordinal());
            out.writeByte(start.consistency().ordinal());
            optional(out, start.startState(), state -> out.writeText(state));
            optional(out, start.endState(), state -> out.writeText(state));
            optional(out, start.stableOid(), oid -> out.writeText(oid));
            list(out, start.domainBindings(), binding -> {
                symbol(out, binding.generic());
                symbol(out, binding.concrete());
            });
        });
    }

    StoredBasket decodeBasket(byte[] bytes) {
        return decodeRecord(BASKET, bytes, in -> {
            long input = in.readLong();
            var id = basket(in);
            var topic = symbol(in);
            var additional = list(in, () -> symbol(in));
            var kind = enumValue(in, BASKET_KINDS);
            var consistency = enumValue(in, CONSISTENCIES);
            var start = optional(in, in::readText);
            var end = optional(in, in::readText);
            var oid = optional(in, in::readText);
            var bindings = list(in, () -> new TransferEvent.DomainBinding(symbol(in), symbol(in)));
            return new StoredBasket(input, new TransferEvent.StartBasket(id, topic, additional, kind,
                    consistency, start, end, oid, bindings));
        });
    }

    record StoredBasket(long input, TransferEvent.StartBasket event) { }

    EncodedObject encodeObject(ObjectHandle handle, long basket, TransferEvent.ObjectEvent event,
                               Optional<SourceId> inputSource, Set<SymbolRef> projection) {
        if (event.operation().isPresent()) {
            throw new ValidationStreamException("Incremental operation in dataset object record");
        }
        var object = event.object();
        var values = object.data().values();
        int fields = values.size();
        int state = FULL;
        if (projection != null) {
            fields = 0;
            for (var slot : projection) {
                if (values.containsKey(slot)) fields++;
            }
            state = fields == 0 ? HEADER_ONLY : PROJECTED;
        }
        var id = object.identity();
        int source = id.source().isEmpty() ? NO_SOURCE : id.source().equals(inputSource) ? INPUT_SOURCE : INLINE_SOURCE;
        var originalBasket = id.originalBasket().orElse(null);
        var tid = id.tid().orElse(null);
        var oid = id.oid().orElse(null);
        String inlineSource = source == INLINE_SOURCE ? id.source().orElseThrow().value() : null;
        int flags = state | (source << SOURCE_SHIFT) | (event.consistency().ordinal() << CONSISTENCY_SHIFT);
        long headerSize = 1 + HEADER_PREFIX + minimumTextBytes(inlineSource);
        if (originalBasket != null) {
            flags |= HAS_ORIGINAL_BASKET;
            headerSize += minimumTextBytes(originalBasket.value()) + 1;
        }
        if (tid != null) {
            flags |= HAS_TID;
            if (tid.origin() == IdOrigin.SYNTHETIC) flags |= SYNTHETIC_TID;
            headerSize += minimumTextBytes(tid.value());
        }
        if (oid != null) {
            flags |= HAS_OID;
            headerSize += minimumTextBytes(oid.value());
        }
        if (headerSize > maxBytes) {
            throw new ValidationLimitException("Stored value exceeds the byte budget");
        }
        // Latin-1 identifiers fit exactly; wider UTF-16 text can still grow within the record budget.
        var head = new RecordOutput(maxBytes, (int) headerSize);
        head.writeByte(OBJECT);
        head.writeLong(handle.ordinal());
        head.writeLong(basket);
        symbol(head, object.type());
        head.writeShort(flags);
        if (originalBasket != null) basket(head, originalBasket);
        if (tid != null) head.writeText(tid.value());
        if (oid != null) head.writeText(oid.value());
        if (inlineSource != null) head.writeText(inlineSource);
        var header = head.toByteArray();
        if (state == HEADER_ONLY) {
            return new EncodedObject(header, Optional.empty());
        }
        int fieldCount = fields;
        var payload = encodeRecord(PAYLOAD, maxBytes - header.length, out -> {
            out.writeLong(handle.ordinal());
            out.writeInt(fieldCount);
            for (var field : values.entrySet()) {
                if (projection == null || projection.contains(field.getKey())) {
                    symbol(out, field.getKey());
                    write(out, field.getValue(), 1);
                }
            }
        });
        return new EncodedObject(header, Optional.of(payload));
    }

    record EncodedObject(byte[] header, Optional<byte[]> payload) { }

    private static long minimumTextBytes(String text) {
        return text == null ? 0 : (long) Integer.BYTES + text.length();
    }

    StoredObjectHeader decodeObjectHeader(ObjectHandle handle, byte[] bytes) {
        return decodeRecord(OBJECT, bytes, in -> {
            checkHandle(handle, in);
            long basket = in.readLong();
            if (basket < 1) throw new IOException("Invalid stored basket ordinal");
            var type = symbol(in);
            int flags = Short.toUnsignedInt(in.readShort());
            if ((flags & ~HEADER_FLAGS) != 0 || (flags & STATE_MASK) > HEADER_ONLY
                    || sourceMode(flags) > INLINE_SOURCE
                    || (flags & (HAS_TID | SYNTHETIC_TID)) == SYNTHETIC_TID) {
                throw new IOException("Invalid dataset object header flags");
            }
            // Check the complete header without rebuilding identity values for type and scope lookups.
            if ((flags & HAS_ORIGINAL_BASKET) != 0) {
                in.skipIdentifier();
                enumValue(in, ID_ORIGINS);
            }
            if ((flags & HAS_TID) != 0) in.skipIdentifier();
            if ((flags & HAS_OID) != 0) in.skipIdentifier();
            if (sourceMode(flags) == INLINE_SOURCE) in.skipIdentifier();
            return new StoredObjectHeader(handle, basket, type, flags, bytes);
        });
    }

    TransferIdentity decodeIdentity(StoredObjectHeader header, DatasetMetadata.Basket context) {
        if (header.basket() != context.handle().ordinal()) {
            throw new ValidationStreamException("Dataset header belongs to another basket");
        }
        return decodeRecord(OBJECT, header.bytes, in -> {
            in.take(HEADER_PREFIX);
            int flags = header.flags;
            var original = (flags & HAS_ORIGINAL_BASKET) == 0 ? Optional.<BasketId>empty() : Optional.of(basket(in));
            var tid = (flags & HAS_TID) == 0 ? Optional.<TransferId>empty() : Optional.of(new TransferId(in.readText(),
                    (flags & SYNTHETIC_TID) == 0 ? IdOrigin.SOURCE : IdOrigin.SYNTHETIC));
            var oid = (flags & HAS_OID) == 0 ? Optional.<ObjectOid>empty() : Optional.of(new ObjectOid(in.readText()));
            var source = switch (sourceMode(flags)) {
                case NO_SOURCE -> Optional.<SourceId>empty();
                case INPUT_SOURCE -> {
                    var shared = context.input().header().source();
                    if (shared.isEmpty()) throw new IOException("Input source is absent from stored input");
                    yield shared;
                }
                case INLINE_SOURCE -> Optional.of(new SourceId(in.readText()));
                default -> throw new IOException("Invalid stored object source mode");
            };
            return new TransferIdentity(context.event().id(), original, tid, oid, source);
        });
    }

    StoredObject decodeObject(StoredObjectHeader header, Optional<byte[]> payload, DatasetMetadata.Basket context) {
        if (payload.isPresent() != header.hasPayload()) {
            throw new ValidationStreamException("Missing or unexpected dataset object payload");
        }
        Structured data;
        if (payload.isPresent()) {
            var bytes = payload.orElseThrow();
            if (bytes.length > maxBytes - header.bytes.length) {
                throw new ValidationLimitException("Stored value exceeds the byte budget");
            }
            data = decodeRecord(PAYLOAD, bytes, in -> {
                checkHandle(header.handle(), in);
                var structure = readStructured(in, header.type(), 0);
                if (header.projected() && structure.values().isEmpty()) {
                    throw new IOException("Dataset projection payload has no fields");
                }
                return structure;
            });
        } else {
            data = new Structured(header.type(), Map.of());
        }
        var object = new TransferObject(decodeIdentity(header, context), data);
        return new StoredObject(context,
                new TransferEvent.ObjectEvent(object, Optional.empty(), header.consistency()), header.projected());
    }

    private static void checkHandle(ObjectHandle handle, RecordInput in) throws IOException {
        if (in.readLong() != handle.ordinal()) throw new IOException("Dataset record belongs to another object handle");
    }

    private static int sourceMode(int flags) {
        return (flags >>> SOURCE_SHIFT) & 3;
    }

    static final class StoredObjectHeader {
        private final ObjectHandle handle;
        private final long basket;
        private final SymbolRef type;
        private final int flags;
        private final byte[] bytes;

        private StoredObjectHeader(ObjectHandle handle, long basket, SymbolRef type, int flags, byte[] bytes) {
            this.handle = handle;
            this.basket = basket;
            this.type = type;
            this.flags = flags;
            this.bytes = bytes;
        }

        ObjectHandle handle() { return handle; }
        long basket() { return basket; }
        SymbolRef type() { return type; }
        boolean projected() { return (flags & STATE_MASK) != FULL; }
        boolean hasPayload() { return (flags & STATE_MASK) != HEADER_ONLY; }
        TransferEvent.Consistency consistency() { return CONSISTENCIES[flags >>> CONSISTENCY_SHIFT]; }
    }

    record StoredObject(DatasetMetadata.Basket context, TransferEvent.ObjectEvent event, boolean projected) {
        long input() { return context.handle().input(); }
        long basket() { return context.handle().ordinal(); }
    }

    private static void basket(RecordOutput out, BasketId id) {
        out.writeText(id.value());
        out.writeByte(id.origin().ordinal());
    }

    private static BasketId basket(RecordInput in) throws IOException {
        return new BasketId(in.readText(), enumValue(in, ID_ORIGINS));
    }

    private byte[] encodeRecord(int kind, Write<RecordOutput> encode) {
        return encodeRecord(kind, maxBytes, encode);
    }

    private byte[] encodeRecord(int kind, int limit, Write<RecordOutput> encode) {
        var out = new RecordOutput(limit);
        out.writeByte(kind);
        encode.accept(out);
        return out.toByteArray();
    }

    TransferValue decode(byte[] bytes) {
        return decodeRecord(VALUE, bytes, in -> read(in, 0));
    }

    private <T> T decodeRecord(int kind, byte[] bytes, ReadRecord<T> read) {
        if (bytes.length > maxBytes) {
            throw new ValidationLimitException("Stored value exceeds the byte budget");
        }
        try {
            var in = new RecordInput(bytes);
            if (in.readUnsignedByte() != kind) {
                throw new IOException("Unexpected stored record kind");
            }
            var value = read.get(in);
            if (in.available() != 0) {
                throw new IOException("Trailing bytes in stored value");
            }
            return value;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (IllegalArgumentException | ClassCastException failure) {
            throw new UncheckedIOException(new IOException("Invalid stored value", failure));
        }
    }

    private void write(RecordOutput out, TransferValue value, int depth) {
        depth(depth);
        switch (value) {
            case Undefined ignored -> out.writeByte(0);
            case Text v -> { out.writeByte(1); out.writeText(v.value()); }
            case BooleanValue v -> { out.writeByte(2); out.writeBoolean(v.value()); }
            case NumberValue v -> {
                out.writeByte(3);
                out.writeText(v.lexeme());
                decimal(out, v.exactValue());
            }
            case Enumeration v -> { out.writeByte(4); list(out, v.path(), out::writeText); }
            case Binary v -> { out.writeByte(5); bytes(out, v.bytes()); }
            case XmlFragment v -> {
                out.writeByte(6);
                out.writeText(v.xml());
                out.writeInt(v.namespaceBindings().size());
                for (var entry : v.namespaceBindings().entrySet()) {
                    out.writeText(entry.getKey());
                    out.writeText(entry.getValue());
                }
            }
            case Oid v -> { out.writeByte(7); out.writeText(v.lexeme()); }
            case ClassName v -> { out.writeByte(8); list(out, v.name().segments(), out::writeText); }
            case AttributePath v -> { out.writeByte(9); list(out, v.name().segments(), out::writeText); }
            case Structured v -> {
                out.writeByte(STRUCTURED_TAG);
                symbol(out, v.type());
                out.writeInt(v.values().size());
                for (var field : v.values().entrySet()) {
                    symbol(out, field.getKey());
                    write(out, field.getValue(), depth + 1);
                }
            }
            case Repeated v -> {
                out.writeByte(11);
                out.writeByte(v.kind().ordinal());
                list(out, v.values(), x -> write(out, x, depth + 1));
            }
            case Invalid v -> {
                out.writeByte(INVALID_TAG);
                writeInvalid(out, v);
            }
            case InvalidReference v -> {
                out.writeByte(INVALID_REFERENCE_TAG);
                out.writeInt(v.components().size());
                for (var component : v.components().entrySet()) {
                    out.writeText(component.getKey());
                    writeInvalid(out, component.getValue());
                }
            }
            case InvalidGeometry v -> {
                out.writeByte(INVALID_GEOMETRY_TAG);
                list(out, v.parts(), part -> {
                    list(out, part.path(), step -> {
                        out.writeByte(step.kind().ordinal());
                        out.writeInt(step.position());
                    });
                    write(out, part.value(), depth + 1);
                });
            }
            case Reference v -> {
                boolean invalidOrder = v.invalidOrderPosition().isPresent();
                out.writeByte(invalidOrder ? INVALID_ORDER_REFERENCE_TAG : 12);
                out.writeBoolean(v.target() instanceof TransferId);
                out.writeText(v.target().value());
                if (v.target() instanceof TransferId tid) {
                    out.writeByte(tid.origin().ordinal());
                }
                optional(out, v.targetBasket(), x -> basket(out, x));
                out.writeBoolean(v.external());
                if (invalidOrder) {
                    writeInvalid(out, v.invalidOrderPosition().orElseThrow());
                } else {
                    optional(out, v.orderPosition(), x -> bytes(out, x.toByteArray()));
                }
            }
            case Coordinate v -> { out.writeByte(13); list(out, v.ordinates(), x -> write(out, x, depth + 1)); }
            case MultiCoordinate v -> { out.writeByte(14); list(out, v.coordinates(), x -> write(out, x, depth + 1)); }
            case Polyline v -> {
                out.writeByte(15);
                list(out, v.parts(), part -> {
                    write(out, part.start(), depth + 1);
                    list(out, part.segments(), segment -> {
                        out.writeBoolean(segment instanceof Arc);
                        write(out, segment.end(), depth + 1);
                        if (segment instanceof Arc arc) {
                            write(out, arc.support(), depth + 1);
                            optional(out, arc.radius(), radius -> {
                                out.writeByte(radius.convention().ordinal());
                                write(out, radius.sourceValue(), depth + 1);
                            });
                        }
                    });
                });
                optional(out, v.lineAttributes(), x -> write(out, x, depth + 1));
            }
            case MultiPolyline v -> { out.writeByte(16); list(out, v.lines(), x -> write(out, x, depth + 1)); }
            case Surface v -> {
                out.writeByte(17);
                writeRing(out, v.shell(), depth);
                list(out, v.holes(), ring -> writeRing(out, ring, depth));
            }
            case MultiSurface v -> { out.writeByte(18); list(out, v.surfaces(), x -> write(out, x, depth + 1)); }
        }
    }

    private TransferValue read(RecordInput in, int depth) throws IOException {
        depth(depth);
        return switch (in.readUnsignedByte()) {
            case 0 -> Undefined.INSTANCE;
            case 1 -> new Text(in.readText());
            case 2 -> new BooleanValue(in.readBoolean());
            case 3 -> new NumberValue(in.readText(), decimal(in));
            case 4 -> new Enumeration(list(in, in::readText));
            case 5 -> new Binary(bytes(in));
            case 6 -> {
                var xml = in.readText();
                var namespaces = new LinkedHashMap<String, String>();
                for (int n = length(in); n > 0; n--) {
                    putUnique(namespaces, in.readText(), in.readText());
                }
                yield new XmlFragment(xml, namespaces);
            }
            case 7 -> new Oid(in.readText());
            case 8 -> new ClassName(new QualifiedName(list(in, in::readText)));
            case 9 -> new AttributePath(new QualifiedName(list(in, in::readText)));
            case STRUCTURED_TAG -> readStructured(in, symbol(in), depth);
            case 11 -> new Repeated(enumValue(in, COLLECTION_KINDS), list(in, () -> read(in, depth + 1)));
            case 12 -> readReference(in, false);
            case INVALID_TAG -> readInvalid(in);
            case INVALID_REFERENCE_TAG -> {
                var components = new LinkedHashMap<String, Invalid>();
                for (int n = length(in); n > 0; n--) {
                    putUnique(components, in.readText(), readInvalid(in));
                }
                yield new InvalidReference(components);
            }
            case INVALID_GEOMETRY_TAG -> new InvalidGeometry(list(in, () -> new InvalidGeometry.Part(
                    list(in, () -> new InvalidGeometry.Step(enumValue(in, GEOMETRY_STEPS), in.readInt())),
                    read(in, depth + 1))));
            case INVALID_ORDER_REFERENCE_TAG -> readReference(in, true);
            case 13 -> new Coordinate(list(in, () -> (NumberValue) read(in, depth + 1)));
            case 14 -> new MultiCoordinate(list(in, () -> (Coordinate) read(in, depth + 1)));
            case 15 -> new Polyline(list(in, () -> {
                var start = (Coordinate) read(in, depth + 1);
                return new CurvePart(start, list(in, () -> {
                    boolean arc = in.readBoolean();
                    var end = (Coordinate) read(in, depth + 1);
                    return arc ? new Arc((Coordinate) read(in, depth + 1), end,
                            optional(in, () -> {
                                var convention = enumValue(in, RADIUS_CONVENTIONS);
                                return new ArcRadius((NumberValue) read(in, depth + 1), convention);
                            })) : new Straight(end);
                }));
            }), optional(in, () -> (Structured) read(in, depth + 1)));
            case 16 -> new MultiPolyline(list(in, () -> (Polyline) read(in, depth + 1)));
            case 17 -> new Surface(readRing(in, depth), list(in, () -> readRing(in, depth)));
            case 18 -> new MultiSurface(list(in, () -> (Surface) read(in, depth + 1)));
            default -> throw new IOException("Unknown stored value tag");
        };
    }

    private static void writeInvalid(RecordOutput out, Invalid invalid) {
        out.writeText(invalid.lexeme());
        out.writeText(invalid.reason());
        out.writeInt(invalid.line());
        out.writeInt(invalid.column());
    }

    private static Invalid readInvalid(RecordInput in) throws IOException {
        return new Invalid(in.readText(), in.readText(), in.readInt(), in.readInt());
    }

    private static Reference readReference(RecordInput in, boolean invalidOrder) throws IOException {
        boolean transferId = in.readBoolean();
        var key = in.readText();
        ObjectKey target = transferId ? new TransferId(key, enumValue(in, ID_ORIGINS)) : new ObjectOid(key);
        var targetBasket = optional(in, () -> basket(in));
        boolean external = in.readBoolean();
        return invalidOrder
                ? new Reference(target, targetBasket, external, Optional.empty(), Optional.of(readInvalid(in)))
                : new Reference(target, targetBasket, external, optional(in, () -> in.readInteger()));
    }

    private Structured readStructured(RecordInput in, SymbolRef type, int depth) throws IOException {
        var fields = new LinkedHashMap<SymbolRef, TransferValue>();
        for (int n = length(in); n > 0; n--) {
            putUnique(fields, symbol(in), read(in, depth + 1));
        }
        return new Structured(type, fields);
    }

    private void writeRing(RecordOutput out, Ring ring, int depth) {
        list(out, ring.lines(), line -> write(out, line, depth + 1));
    }

    private Ring readRing(RecordInput in, int depth) throws IOException {
        return new Ring(list(in, () -> (Polyline) read(in, depth + 1)));
    }

    private void symbol(RecordOutput out, SymbolRef ref) {
        out.writeInt(plan.storedSymbolId(ref));
    }

    private SymbolRef symbol(RecordInput in) throws IOException {
        return plan.storedSymbol(in.readInt());
    }

    private static void depth(int depth) {
        if (depth > MAX_DEPTH) {
            throw new ValidationLimitException("Stored value exceeds the depth budget");
        }
    }

    private static void bytes(RecordOutput out, byte[] value) {
        out.writeInt(value.length);
        out.write(value);
    }

    private static byte[] bytes(RecordInput in) throws IOException {
        return in.readBytes(length(in));
    }

    private static void decimal(RecordOutput out, BigDecimal value) {
        var unscaled = value.unscaledValue();
        if (unscaled.bitLength() >= Long.SIZE) {
            out.writeByte(0);
            bytes(out, unscaled.toByteArray());
        } else {
            long compact = unscaled.longValue();
            if (compact == (byte) compact) {
                out.writeByte(1);
                out.writeByte((int) compact);
            } else if (compact == (short) compact) {
                out.writeByte(2);
                out.writeShort((int) compact);
            } else if (compact == (int) compact) {
                out.writeByte(4);
                out.writeInt((int) compact);
            } else {
                out.writeByte(8);
                out.writeLong(compact);
            }
        }
        out.writeInt(value.scale());
    }

    private static BigDecimal decimal(RecordInput in) throws IOException {
        int width = in.readUnsignedByte();
        if (width == 0) {
            var unscaled = in.readInteger();
            return new BigDecimal(unscaled, in.readInt());
        }
        long unscaled = switch (width) {
            case 1 -> (byte) in.readUnsignedByte();
            case 2 -> in.readShort();
            case 4 -> in.readInt();
            case 8 -> in.readLong();
            default -> throw new IOException("Unknown stored decimal width");
        };
        return BigDecimal.valueOf(unscaled, in.readInt());
    }

    private static <E> E enumValue(RecordInput in, E[] values) throws IOException {
        int index = in.readUnsignedByte();
        if (index >= values.length) {
            throw new IOException("Unknown stored enum value");
        }
        return values[index];
    }

    private static <K, V> void putUnique(Map<K, V> fields, K key, V value) throws IOException {
        if (fields.putIfAbsent(key, value) != null) {
            throw new IOException("Duplicate field in stored value");
        }
    }

    private static int length(RecordInput in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > in.available()) {
            throw new IOException("Invalid stored length");
        }
        return n;
    }

    private static <T> void list(RecordOutput out, List<T> values, Write<T> write) {
        out.writeInt(values.size());
        for (var value : values) {
            write.accept(value);
        }
    }

    private static <T> List<T> list(RecordInput in, Read<T> read) throws IOException {
        int n = length(in);
        var values = new ArrayList<T>();
        for (int i = 0; i < n; i++) {
            values.add(read.get());
        }
        return values;
    }

    private static <T> void optional(RecordOutput out, Optional<T> value, Write<T> write) {
        out.writeBoolean(value.isPresent());
        if (value.isPresent()) {
            write.accept(value.orElseThrow());
        }
    }

    private static <T> Optional<T> optional(RecordInput in, Read<T> read) throws IOException {
        return in.readBoolean() ? Optional.of(read.get()) : Optional.empty();
    }

    private static final class RecordOutput {
        private final int limit;
        private byte[] data;
        private int position;

        RecordOutput(int limit) {
            this(limit, Math.min(limit, 128));
        }

        RecordOutput(int limit, int initialSize) {
            this.limit = limit;
            data = new byte[initialSize];
        }

        private int reserve(int length) {
            if (length > limit - position) {
                throw new ValidationLimitException("Stored value exceeds the byte budget");
            }
            int start = position;
            position += length;
            if (position > data.length) {
                int growth = (int) Math.min(limit, 2L * data.length);
                data = Arrays.copyOf(data, Math.max(position, growth));
            }
            return start;
        }

        void writeByte(int value) {
            int start = reserve(1);
            data[start] = (byte) value;
        }

        void writeBoolean(boolean value) {
            writeByte(value ? 1 : 0);
        }

        void writeShort(int value) {
            putShort(reserve(Short.BYTES), value);
        }

        private void putShort(int start, int value) {
            data[start] = (byte) (value >>> 8);
            data[start + 1] = (byte) value;
        }

        void writeInt(int value) {
            putInt(reserve(Integer.BYTES), value);
        }

        private void putInt(int start, int value) {
            putShort(start, value >>> 16);
            putShort(start + Short.BYTES, value);
        }

        void writeLong(long value) {
            int start = reserve(Long.BYTES);
            putInt(start, (int) (value >>> 32));
            putInt(start + Integer.BYTES, (int) value);
        }

        void writeText(String text) {
            int length = text.length();
            int marker = reserve(Integer.BYTES);
            int start = reserve(length);
            for (int i = 0; i < length; i++) {
                char unit = text.charAt(i);
                if (unit > 0xff) {
                    reserve(length);
                    putInt(marker, ~length);
                    for (int j = 0; j < length; j++) {
                        putShort(start + j * Character.BYTES, text.charAt(j));
                    }
                    return;
                }
                data[start + i] = (byte) unit;
            }
            putInt(marker, length);
        }

        void write(byte[] value) {
            int start = reserve(value.length);
            System.arraycopy(value, 0, data, start, value.length);
        }

        byte[] toByteArray() {
            return data.length == position ? data : Arrays.copyOf(data, position);
        }
    }

    private static final class RecordInput {
        private final byte[] data;
        private int position;

        RecordInput(byte[] data) {
            this.data = data;
        }

        int available() {
            return data.length - position;
        }

        private int take(int length) throws IOException {
            if (length > available()) {
                throw new IOException("Truncated stored value");
            }
            int start = position;
            position += length;
            return start;
        }

        int readUnsignedByte() throws IOException {
            return data[take(1)] & 0xff;
        }

        boolean readBoolean() throws IOException {
            return switch (readUnsignedByte()) {
                case 0 -> false;
                case 1 -> true;
                default -> throw new IOException("Invalid stored flag");
            };
        }

        short readShort() throws IOException {
            return (short) unsignedShort(take(Short.BYTES));
        }

        private int unsignedShort(int start) {
            return ((data[start] & 0xff) << 8) | (data[start + 1] & 0xff);
        }

        int readInt() throws IOException {
            int start = take(Integer.BYTES);
            return (unsignedShort(start) << 16) | unsignedShort(start + Short.BYTES);
        }

        long readLong() throws IOException {
            return ((long) readInt() << 32) | Integer.toUnsignedLong(readInt());
        }

        String readText() throws IOException {
            int marker = readInt();
            int start = position;
            position += textBytes(marker);
            if (marker >= 0) {
                return new String(data, start, marker, StandardCharsets.ISO_8859_1);
            }
            int length = ~marker;
            char[] units = new char[length];
            for (int i = 0; i < length; i++) {
                units[i] = (char) unsignedShort(start + i * Character.BYTES);
            }
            return new String(units);
        }

        void skipIdentifier() throws IOException {
            int size = textBytes(readInt());
            if (size == 0) throw new IOException("Empty stored identifier");
            position += size;
        }

        private int textBytes(int marker) throws IOException {
            if (marker >= 0 && marker <= available()) return marker;
            if (marker < -1 && ~marker <= available() / Character.BYTES) return (~marker) * Character.BYTES;
            throw new IOException("Truncated stored text");
        }

        byte[] readBytes(int length) throws IOException {
            int start = take(length);
            return Arrays.copyOfRange(data, start, position);
        }

        BigInteger readInteger() throws IOException {
            int length = length(this);
            if (length == 0) {
                throw new IOException("Empty stored integer");
            }
            return new BigInteger(data, take(length), length);
        }
    }

    @FunctionalInterface
    private interface ReadRecord<T> { T get(RecordInput in) throws IOException; }

    @FunctionalInterface
    private interface Read<T> { T get() throws IOException; }

    @FunctionalInterface
    private interface Write<T> { void accept(T value); }
}
