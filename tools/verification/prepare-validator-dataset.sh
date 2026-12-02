#!/bin/sh
set -eu

# Called before the benchmark input manifest is written.
root=${1:?Provide the directory for the benchmark inputs}

reference_inventory_transfer() {
    awk -v sector="$1" -v first_basket="$2" -v damaged="$3" \
        -v baskets="${4:-3}" -v model="${5:-ReferenceInventory24}" '
        function field(name, value) {
            return "<" name ">" value "</" name ">"
        }

        function notes(label, point, offset, result, i) {
            result = label " for survey point " point "."
            for (i = 0; i < 4 + (point + offset) % 6; i++) {
                result = result " " observations[(point * 13 + offset + i) % 7 + 1]
            }
            return result
        }

        function target(point, id, serial, record, detail, inspection, d) {
            serial = "Inventory entry " point
            record = field("code", point) field("serial", serial)
            record = record field("description", notes("Field assessment", point, 0))
            record = record field("maintenance", notes("Maintenance record", point, 1))
            record = record field("access", notes("Access conditions", point, 2))
            record = record field("remarks", notes("Register remarks", point, 3))
            for (d = 0; d < 2; d++) {
                detail = field("label", serial)
                detail = detail field("notes", notes("Inspection details", point, 2 * d))
                detail = detail field("delta", (point % 40 - 20 + d) ".25")
                inspection = d == 0 ? "initialInspection" : "followUpInspection"
                record = record field(inspection, field("Detail", detail))
            }
            printf "<Target i:tid=\"%s\">%s</Target>\n", id, record
        }

        function header_item(id, ref) {
            printf "<HeaderItem i:tid=\"observation-%d\"><pointer><Pointer><target i:ref=\"%s\"/></Pointer></pointer></HeaderItem>\n", id, ref
        }

        function value_item(point, expected, ref) {
            printf "<ValueItem i:tid=\"verification-%d\">%s<pointer><Pointer><target i:ref=\"%s\"/></Pointer></pointer></ValueItem>\n", point, field("expected", expected), ref
        }

        function survey_oid(point) {
            return sprintf("a9d10000-7e11-4ca1-8111-%012d", point)
        }

        function scale_basket(b, broken, first, next_first, point, key, local_key, reading, fields, i) {
            first = 250 * b
            next_first = 250 * ((b + baskets) % (4 * baskets))
            # Each observation checks only a target header in the next input.
            for (i = 0; i < 1250; i++) {
                point = next_first + (i * 73 + b * 19) % 250
                if (broken && i == 1249) point = 9999999
                header_item(1250 * b + i, survey_oid(point))
            }
            for (i = 0; i < 250; i++) {
                point = first + i
                value_item(point, point, survey_oid(point))
                target(point, survey_oid(point))
                printf "<Note i:tid=\"note-%d\">%s</Note>\n", point, field("description", "Field visit " point)
            }
            for (i = 0; i < 500; i++) {
                key = broken && i == 497 ? 3 : 2 * first + i
                local_key = broken && i == 498 ? 496 : i
                reading = broken && i == 499 ? "unreadable" : i % 100 ".25"
                fields = field("district", "District " int(key / 100)) field("number", key % 100)
                fields = fields field("register", "Register " int(local_key / 50)) field("seat", local_key % 50)
                fields = fields field("reading", reading)
                printf "<RegisterItem i:tid=\"register-%d\">%s</RegisterItem>\n", 2 * first + i, fields
            }
        }

        BEGIN {
            observations[1] = "The western approach remains open to pedestrians along the marked survey corridor."
            observations[2] = "Archive coordinates were checked against the current register during the field visit."
            observations[3] = "The maintenance crew recorded seasonal changes along the lower embankment."
            observations[4] = "The survey marker is visible from the paved road after the first bend."
            observations[5] = "A follow-up visit is scheduled after the next inspection of the drainage channel."
            observations[6] = "The cantonal survey office has discussed the revised access with the land manager."
            observations[7] = "The photograph facing the opposite slope shows the surrounding property boundaries."
            print "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            print "<i:transfer xmlns:i=\"http://www.interlis.ch/xtf/2.4/INTERLIS\" xmlns=\"http://www.interlis.ch/xtf/2.4/" model "\">"
            print "<i:headersection><i:models><i:model>" model "</i:model></i:models><i:sender>benchmark</i:sender></i:headersection>"
            print "<i:datasection>"
            for (b = first_basket; b < first_basket + baskets; b++) {
                print "<Data i:bid=\"sector-" sector "-" (b - first_basket + 1) "\">"
                if (model == "StorageInventory24") {
                    scale_basket(b, damaged == "yes" && b == 4 * baskets - 1)
                    print "</Data>"
                    continue
                }
                for (i = 0; i < 1800; i++) {
                    point = 200 * b + (i * 73 + b * 19) % 200
                    ref = damaged == "yes" && b == 0 && i == 0 ? "target-not-delivered" : "survey-point-" point
                    header_item(1800 * b + i, ref)
                }
                for (i = 0; i < 200; i++) {
                    point = 200 * b + i
                    expected = damaged == "yes" && point == 0 ? "unreadable" : (damaged == "yes" && point == 1 ? 1199 : point)
                    value_item(point, expected, "survey-point-" point)
                }
                for (i = 0; i < 200; i++) {
                    point = 200 * b + i
                    target(point, "survey-point-" point)
                }
                print "</Data>"
            }
            print "</i:datasection></i:transfer>"
        }
    '
}

reference_inventory_model() {
    cat <<MODEL
INTERLIS 2.4;
MODEL $1 (en) AT "https://example.org/validator-benchmark" VERSION "1" =
  TOPIC Data =
    STRUCTURE Detail =
      label : MANDATORY TEXT*80;
      notes : MANDATORY TEXT*1024;
      delta : MANDATORY -100.00 .. 100.00;
    END Detail;
    CLASS Target =
MODEL
    if [ "$1" = StorageInventory24 ]; then
        printf '      OID AS INTERLIS.UUIDOID;\n'
    fi
    cat <<MODEL
      code : MANDATORY 0 .. $2;
      serial : MANDATORY TEXT*40;
      description : MANDATORY TEXT*1024;
      maintenance : MANDATORY TEXT*1024;
      access : MANDATORY TEXT*1024;
      remarks : MANDATORY TEXT*1024;
      initialInspection : MANDATORY Detail;
      followUpInspection : MANDATORY Detail;
    END Target;
    STRUCTURE Pointer =
      target : MANDATORY REFERENCE TO ${3:+$3 }Target;
    END Pointer;
    CLASS HeaderItem =
      pointer : MANDATORY Pointer;
    END HeaderItem;
    CLASS ValueItem =
      expected : MANDATORY 0 .. $2;
      pointer : MANDATORY Pointer;
      !! Each inspection must identify this point and supply independent evidence.
      MANDATORY CONSTRAINT ReadRecordedCode:
        pointer->target->serial == pointer->target->initialInspection->label AND
        pointer->target->serial == pointer->target->followUpInspection->label AND
        pointer->target->description != pointer->target->remarks AND
        pointer->target->maintenance != pointer->target->access AND
        pointer->target->initialInspection->notes != pointer->target->followUpInspection->notes AND
        pointer->target->initialInspection->delta < pointer->target->followUpInspection->delta AND
        pointer->target->code == expected;
    END ValueItem;
MODEL
    if [ "$1" = StorageInventory24 ]; then
        cat <<'MODEL'
    CLASS Note =
      description : MANDATORY TEXT*80;
    END Note;
    CLASS RegisterItem =
      district : MANDATORY TEXT*24;
      number : MANDATORY 0 .. 99;
      register : MANDATORY TEXT*24;
      seat : MANDATORY 0 .. 49;
      reading : MANDATORY 0.00 .. 100.00;
      UNIQUE GlobalNumber: district, number;
      UNIQUE (BASKET) BasketSeat: register, seat;
    END RegisterItem;
MODEL
    fi
    cat <<MODEL
  END Data;
END $1.
MODEL
}

reference_inventory() {
    directory="$root/p2-reference-24"
    mkdir -p "$directory/models"
    reference_inventory_model ReferenceInventory24 1199 > "$directory/models/ReferenceInventory24.ili"
    reference_inventory_transfer east 0 no > "$directory/sector-east.xtf"
    reference_inventory_transfer west 3 no > "$directory/sector-west.xtf"
    reference_inventory_transfer east 0 yes > "$directory/sector-east-damaged.xtf"
}

storage_scale() {
    directory="$root/storage-scale-24"
    mkdir -p "$directory/models"
    reference_inventory_model StorageInventory24 99999 '(EXTERNAL)' > "$directory/models/StorageInventory24.ili"
    for size in 250000 1000000; do
        baskets=$((size / 10000))
        mkdir -p "$directory/$size"
        for input in 0 1 2 3; do
            reference_inventory_transfer "$input" "$((input * baskets))" no "$baskets" StorageInventory24 \
                > "$directory/$size/sector-$input.xtf"
        done
        reference_inventory_transfer 3 "$((3 * baskets))" yes "$baskets" StorageInventory24 \
            > "$directory/$size/sector-3-damaged.xtf"
    done
}

scalar() {
    directory="$root/$1"
    model=$2 count=$3 baskets=$4 extended=$5
    shift 5
    mkdir -p "$directory/models"
    {
        cat <<MODEL
INTERLIS 2.3;
MODEL $model (en) AT "https://example.org/perf" VERSION "1" =
  TOPIC Data =
    CLASS Item =
      code : MANDATORY TEXT*40;
      number : MANDATORY 0..1000000;
      amount : MANDATORY 0.00..1000000.00;
      active : MANDATORY BOOLEAN;
      label : MANDATORY TEXT*40;
      other : MANDATORY 0..1000000;
MODEL
        if [ "$extended" = yes ]; then
            cat <<'MODEL'
      station : MANDATORY TEXT*40;
      distance : MANDATORY 0.00..1000000.00;
      catalogue : MANDATORY 0..1000000;
      sample : MANDATORY TEXT*40;
MODEL
        fi
        for fields do printf '      UNIQUE %s;\n' "$fields"; done
        cat <<MODEL
    END Item;
  END Data;
END $model.
MODEL
    } > "$directory/models/$model.ili"
    variants=data
    if [ "$model" = Perf23Unique4 ]; then variants="data few-errors frequent-errors"; fi
    for variant in $variants; do
        awk -v model="$model" -v count="$count" -v baskets="$baskets" -v variant="$variant" -v extended="$extended" '
            BEGIN {
                # Match the four-rule 2026-11-27 audit input at the original object count.
                printf "<?xml version=\"1.0\" encoding=\"UTF-8\"?><TRANSFER xmlns=\"http://www.interlis.ch/INTERLIS2.3\">"
                printf "<HEADERSECTION VERSION=\"2.3\" SENDER=\"performance-probe\"><MODELS>"
                printf "<MODEL NAME=\"%s\" VERSION=\"1\" URI=\"https://example.org/perf\"/>", model
                printf "</MODELS></HEADERSECTION><DATASECTION>"
                basket = model ".Data"
                item = basket ".Item"
                perBasket = count / baskets
                for (b = 0; b < baskets; b++) {
                    bid = baskets == 1 ? "basket" : "basket-" b
                    print "<" basket " BID=\"" bid "\">"
                    for (n = b * perBasket; n < (b + 1) * perBasket; n++) {
                        number = n
                        active = "true"
                        other = n
                        if (variant == "few-errors" && n == 8) {
                            number = "invalid"
                            active = "invalid"
                        }
                        if (variant == "few-errors" && n == 9) number = 7
                        if (variant == "frequent-errors") {
                            number = n % 10 == 0 ? "invalid" : n % 1000
                            other = int(n / 10)
                        }
                        printf "<%s TID=\"o%d\"><code>code-%d</code><number>%s</number>", item, n, n, number
                        printf "<amount>%d.25</amount><active>%s</active><label>ordinary label</label><other>%d</other>", n, active, other
                        if (extended == "yes") {
                            printf "<station>Station %d</station><distance>%d.75</distance>", count - 1 - n, n * 13 % count
                            printf "<catalogue>%d</catalogue><sample>Survey sample %d</sample>", n * 7 % count, n
                        }
                        printf "</%s>\n", item
                    }
                    printf "</%s>", basket
                    if (baskets > 1) print ""
                }
                printf "</DATASECTION></TRANSFER>"
            }
        ' > "$directory/$variant.xtf"
    done
}

case ${2:-} in
    p2-reference) reference_inventory; exit ;;
    storage-scale) storage_scale; exit ;;
    p2-extra)
        scalar unique-work-4-10000-many-baskets WorkUnique4 10000 100 yes code number amount other
        mkdir -p "$root/scalar-24"
        awk '
            /^<Item i:tid="item-/ && ++items % 2 == 0 {
                if (!sub(/<sample>[0-9]+[.]00<\/sample>/, "<sample>abc</sample>")) exit 1
                replaced++
            }
            { print }
            END { if (items != 60000 || replaced != 30000) exit 1 }
        ' "${3:?Provide the frozen valid scalar XTF 2.4}" > "$root/scalar-24/frequent.xtf"
        exit ;;
    '') ;;
    *) printf 'Unknown benchmark dataset %s\n' "$2" >&2; exit 2 ;;
esac

xtf24() {
    awk -v model="$1" -v variant="$2" '
        function field(name, value) {
            return "<" name ">" value "</" name ">"
        }

        function detail(label, notes, delta) {
            return field("details", field("Detail", field("label", label) field("notes", notes) field("delta", delta)))
        }

        BEGIN {
            print "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            print "<i:transfer xmlns:i=\"http://www.interlis.ch/xtf/2.4/INTERLIS\" xmlns=\"http://www.interlis.ch/xtf/2.4/" model "\">"
            print "<i:headersection><i:models><i:model>" model "</i:model></i:models><i:sender>benchmark</i:sender></i:headersection>"
            print "<i:datasection>"
            if (model == "CompositeUnique24") {
                split("road woodland grassland water", kinds)
                for (basket = 0; basket < 4; basket++) {
                    print "<Data i:bid=\"area-" basket "\">"
                    for (i = 0; i < 10000; i++) {
                        n = basket * 10000 + i
                        keys = field("region", "District " int(n / 100)) field("number", i % 100)
                        keys = keys field("kind", kinds[n % 4 + 1]) field("serial", int(n / 8)) field("active", n % 8 < 4 ? "true" : "false")
                        keys = keys field("sector", int(i / 100)) field("ticket", "Ticket " (99 - i % 100))
                        description = "Survey entry " n " for the annual inventory. Access via the existing path on the east side of the site."
                        remarks = "The previous description was reviewed with the field team. The next inspection will check the boundary markers."
                        details = detail("Field inspection", "The northern marker remains visible from the public footpath.", (n % 40 - 20) ".25")
                        details = details detail("Archive review", "Original survey notes retained in the regional record.", (n % 80 - 40) ".75")
                        printf "<Item i:tid=\"entry-%d\">%s%s%s%s</Item>\n", n, keys, field("description", description), field("remarks", remarks), details
                        if (i % 4 == 3) {
                            printf "<Note i:tid=\"note-%d\">%s</Note>\n", n, field("description", "Follow-up scheduled for " kinds[int(i / 4) % 4 + 1] " site " n)
                        }
                    }
                    print "</Data>"
                }
            } else {
                print "<Data i:bid=\"late-targets\">"
                for (n = 0; n < 1000; n++) {
                    target = variant == "duplicate" && n == 2 ? 1 : n
                    link = "<target i:ref=\"target-" target "\"/>"
                    printf "<Item i:tid=\"entry-%d\">%s%s</Item>\n", n, field("label", "Survey entry " n), field("pointer", field("Pointer", link))
                }
                for (n = 0; n < 1000; n++) {
                    printf "<Target i:tid=\"target-%d\">%s</Target>\n", n, field("serial", "Record number " n)
                }
                print "</Data>"
            }
            print "</i:datasection></i:transfer>"
        }
    '
}

scalar unique-none-23 Perf23 50000 1 no
scalar unique-number-23 Perf23UniqueNumber 50000 1 no number
scalar unique-text-23 Perf23UniqueText 50000 1 no code
scalar unique-four-23 Perf23Unique4 50000 1 no code number amount other

# All six work probes use the same fields/objects and four equally populated baskets.
for count in 1000 10000; do
    scalar "unique-work-1-$count" WorkUnique1 "$count" 4 yes code
    scalar "unique-work-4-$count" WorkUnique4 "$count" 4 yes code number amount other
    scalar "unique-work-8-$count" WorkUnique8 "$count" 4 yes code number amount other station distance catalogue sample
done

directory="$root/unique-composite-24"
mkdir -p "$directory/models"
cat > "$directory/models/CompositeUnique24.ili" <<'MODEL'
INTERLIS 2.4;
MODEL CompositeUnique24 (en) AT "https://example.org/validator-benchmark" VERSION "1" =
  TOPIC Data =
    STRUCTURE Detail =
      label : MANDATORY TEXT*40;
      notes : MANDATORY TEXT*120;
      delta : MANDATORY -100.00 .. 100.00;
    END Detail;
    CLASS Item =
      region : MANDATORY TEXT*24;
      number : MANDATORY 0 .. 99;
      kind : MANDATORY (road, woodland, grassland, water);
      serial : MANDATORY 0 .. 10000;
      active : MANDATORY BOOLEAN;
      sector : MANDATORY 0 .. 99;
      ticket : MANDATORY TEXT*24;
      description : MANDATORY TEXT*160;
      remarks : MANDATORY TEXT*160;
      details : LIST {2} OF Detail;
      UNIQUE region, number;
      UNIQUE kind, serial, active;
      UNIQUE (BASKET) sector, number;
      UNIQUE WHERE active: region, ticket;
    END Item;
    CLASS Note =
      description : MANDATORY TEXT*120;
    END Note;
  END Data;
END CompositeUnique24.
MODEL
xtf24 CompositeUnique24 data > "$directory/data.xtf"

directory="$root/unique-reference-24"
mkdir -p "$directory/models"
cat > "$directory/models/ReferenceUnique24.ili" <<'MODEL'
INTERLIS 2.4;
MODEL ReferenceUnique24 (en) AT "https://example.org/validator-benchmark" VERSION "1" =
  TOPIC Data =
    CLASS Target =
      serial : MANDATORY TEXT*40;
    END Target;
    STRUCTURE Pointer =
      target : MANDATORY REFERENCE TO Target;
    END Pointer;
    CLASS Item =
      label : MANDATORY TEXT*40;
      pointer : MANDATORY Pointer;
      UNIQUE label;
      UNIQUE pointer->target->serial;
    END Item;
  END Data;
END ReferenceUnique24.
MODEL
for variant in data duplicate; do
    xtf24 ReferenceUnique24 "$variant" > "$directory/$variant.xtf"
done
