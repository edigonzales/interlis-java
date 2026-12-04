"""P4.4 reference controls and fresh-process comparisons on the frozen inputs."""

from dataclasses import dataclass
from decimal import Decimal
import json
from pathlib import Path
import re

from benchmark import root

RAW = root()
P4 = RAW / "p4"

BOOTSTRAP = ('-Xms256m', '-Xmx2g', '-XX:+UseG1GC')
CLI_EXIT = {'fff-ag-complete': 5}
REFERENCE_VERSION = 'ilivalidator-1.15.1-97d726a343d20eeb12c42f944156f68e8c168a04'
IOX_VERSION = 'iox-ili-1.24.6-31163d966981731ca7e82d9f80a10156bba34d7b'
SET_CHECK = r'(?im)^Info: validate set constraint [^\n]+'
GAP = r'(?i)Gap coord'
SET_FALSE = r'(?i)Set Constraint .* is not true'
OVERLAP = r'(?i)(overlap|overlay|intersection)'
SELF_INTERSECTION = r'(?i)(intersection|crossing)'
HOLE = r'(?i)(hole|shell|outside|exterior|outerboundary)'
ARC = r'(?i)(arc|overlap|intersection)'


@dataclass(frozen=True)
class Fixture:
    name: str
    models: Path
    data: Path
    objects: int
    backend: str
    codes: tuple = ()
    reference_error: str = ''
    reference_checks: tuple = ()
    exit_c: int = 0
    unchecked: tuple = ()
    local_topology_only: bool = False


def reference_area(*attributes):
    return tuple(r'(?m)^Info: validate AREA ' + re.escape(attr) + r'\.\.\.' for attr in attributes)


def main_fixtures():
    specifications = (
        ('area-23', 1315, 'memory', reference_area('AreaBenchmark23.Data.Parcel.shape')),
        ('area-24', 1327, 'memory', reference_area('AreaBenchmark24.Data.Parcel.shape', 'AreaBenchmark24.Data.MultiParcel.shape')),
        ('without-gaps-24', 1315, 'memory', (SET_CHECK,)),
        ('fff-ag-complete', 19123, 'mvstore', reference_area('Fruchtfolgeflaechen_LV95_V1.Geobasisdaten.Fruchtfolgeflaeche.Geometrie')),
        ('so-buildings', 112210, 'mvstore', ()),
        ('so-geology', 15195, 'file-pool', ()),
    )
    for name, objects, backend, reference_checks in specifications:
        frozen = RAW / 'continue-inputs' if name.startswith('so-') else P4 / 'inputs'
        directory = frozen / name
        unchecked = ('NO_VIOLATION_IN_AVAILABLE_SCOPE predefined:ILI23:METAOBJECT.NameUnique',) if name in CLI_EXIT else ()
        yield Fixture(name, directory / 'models', directory / 'data.xtf', objects, backend,
                      reference_checks=reference_checks, exit_c=CLI_EXIT.get(name, 0), unchecked=unchecked)


def rows(source, record, count):
    with source.open() as data:
        header = ''.join(next(data) for _ in range(4))
        basket = re.findall(r'<([\w.]+) (?:i:)?BID=', header, re.IGNORECASE)
        if len(basket) != 1:
            raise ValueError((source, basket))
        found = []
        for line in data:
            if line.startswith(f'<{record} '):
                found.append(line)
                if len(found) == count:
                    break
    if len(found) != count:
        raise ValueError((source, record, len(found)))
    if '<i:datasection>' in header:
        end = f'</{basket[0]}></i:datasection></i:transfer>\n'
    else:
        end = f'</{basket[0]}></DATASECTION></TRANSFER>\n'
    return header, found, end


def write_control(name, header, content, end):
    path = CONTROL_DIR / f'{name}.xtf'
    path.write_text(header + ''.join(content) + end, encoding='utf-8')
    return path


def control(base, name, header, content, end, codes=(), error='', checks=None, local_topology_only=False):
    return Fixture(name, base.models, write_control(name, header, content, end),
                   len(content), base.backend, codes, error,
                   base.reference_checks if checks is None else checks, 1 if codes else 0,
                   local_topology_only=local_topology_only)


def duplicate_area_controls(base, record, checks):
    header, content, end = rows(base.data, record, 2)
    tid = r'(?i)\b((?:i:)?tid=")([^"]+)(")'
    second_tid = re.search(tid, content[1])[2]
    duplicate = re.sub(tid, lambda match: match[1] + second_tid + match[3], content[0], count=1)
    return [
        control(base, base.name + '-' + record.rsplit('.', 1)[-1] + '-valid', header, content, end, checks=checks),
        control(base, base.name + '-' + record.rsplit('.', 1)[-1] + '-overlap', header, [content[0], duplicate], end,
                ('GEOMETRY_AREA_OVERLAP', 'GEOMETRY_BOUNDARY_MISMATCH'), OVERLAP, checks),
    ]


def boundary(points, version, origin=(0, 0), scale='1'):
    tags = ('g:polyline', 'g:coord', 'g:arc', 'g:c1', 'g:c2', 'g:a1', 'g:a2') if version == 24 else (
        'POLYLINE', 'COORD', 'ARC', 'C1', 'C2', 'A1', 'A2')
    polyline, coord, arc, c1, c2, a1, a2 = tags

    def ordinate(tag, value, offset):
        return f'<{tag}>{Decimal(offset) + Decimal(value) * Decimal(scale):f}</{tag}>'

    parts = []
    for point in points:
        endpoint = ordinate(c1, point[0], origin[0]) + ordinate(c2, point[1], origin[1])
        if len(point) == 2:
            parts.append(f'<{coord}>{endpoint}</{coord}>')
        else:
            support = ordinate(a1, point[2], origin[0]) + ordinate(a2, point[3], origin[1])
            parts.append(f'<{arc}>{endpoint}{support}</{arc}>')
    return f'<{polyline}>' + ''.join(parts) + f'</{polyline}>'


def polygon(boundaries, version):
    if version == 23:
        return '<SURFACE>' + ''.join(f'<BOUNDARY>{value}</BOUNDARY>' for value in boundaries) + '</SURFACE>'
    exterior, *interior = boundaries
    return '<g:surface><g:exterior>' + exterior + '</g:exterior>' + ''.join(
        f'<g:interior>{value}</g:interior>' for value in interior) + '</g:surface>'


def geometry_record(record, field, boundaries, version):
    value = f'<{field}>' + polygon(boundaries, version) + f'</{field}>'
    output, replacements = re.subn(f'<{field}>.*?</{field}>', lambda _: value, record, count=1)
    if replacements != 1:
        raise ValueError(field)
    return output


def surface_controls(base, record):
    header, content, end = rows(base.data, record, 1)
    origin = (2600000, 1200000)
    outer = boundary([(0, 0), (8, 0), (8, 8), (0, 8), (0, 0)], 23, origin)
    interior = boundary([(2, 2), (4, 2), (4, 4, 5, 3), (2, 4), (2, 2)], 23, origin)
    escaped = boundary([(10, 2), (12, 2), (12, 4, 13, 3), (10, 4), (10, 2)], 23, origin)
    crossing = boundary([(0, 0), (4, 4), (0, 4), (3, 0), (0, 0)], 23, origin)
    field = 'Geometrie'
    return [
        control(base, base.name + '-original-surface', header, content, end),
        control(base, base.name + '-curved-hole', header, [geometry_record(content[0], field, [outer, interior], 23)], end),
        control(base, base.name + '-outside-hole', header, [geometry_record(content[0], field, [outer, escaped], 23)], end,
                ('GEOMETRY_HOLE_OUTSIDE_SHELL',), HOLE),
        control(base, base.name + '-self-intersection', header, [geometry_record(content[0], field, [crossing], 23)], end,
                ('GEOMETRY_SELF_INTERSECTION',), SELF_INTERSECTION),
    ]


def build_controls():
    CONTROL_DIR.mkdir(exist_ok=True)
    main = {fixture.name: fixture for fixture in main_fixtures()}
    area23 = main['area-23']
    area24 = main['area-24']
    native = duplicate_area_controls(area23, 'AreaBenchmark23.Data.Parcel', area23.reference_checks)
    native += duplicate_area_controls(area24, 'Parcel', (area24.reference_checks[0],))
    native += duplicate_area_controls(area24, 'MultiParcel', (area24.reference_checks[1],))

    # Adjacent arc and line cross twice; the circle has radius 5, chord length 8,
    # and overlap height 2 before scaling. Both sides of 0.05 are well separated.
    outline = [(9, 0), (0, 3, 4, 5), (9, 3), (12, 3), (12, -3), (9, -3), (9, 0)]
    for base, record, version in ((area23, 'AreaBenchmark23.Data.Parcel', 23), (area24, 'Parcel', 24)):
        header, content, end = rows(base.data, record, 1)
        for size, scale, codes in (('below', '0.02', ()), ('above', '0.03', ('GEOMETRY_SELF_INTERSECTION',))):
            wire = boundary(outline, version, (10, 10), scale)
            item = geometry_record(content[0], 'shape', [wire], version)
            native.append(control(base, f'{base.name}-arc-{size}-tolerance', header, [item], end,
                                  codes, ARC if codes else '', checks=(), local_topology_only=True))

    gap = []
    for name, objects in (('without-gaps-missing', 1314), ('without-gaps-where', 1315)):
        folder = P4 / 'inputs' / name
        gap.append(Fixture(name, folder / 'models', folder / 'data.xtf', objects, 'memory',
                           ('SET_CONSTRAINT_FALSE',), GAP, (SET_CHECK,), 1))
    gap += [
        Fixture('curved-gap', FIXTURES / 'gap', FIXTURES / 'gap/TangentIsland.xtf', 2, 'memory',
                ('SET_CONSTRAINT_FALSE',), GAP, (SET_CHECK,), 1),
        Fixture('gap-after-tolerated-overlap', FIXTURES / 'gap', FIXTURES / 'gap/AlgebraicWitness.xtf', 3, 'memory',
                ('SET_CONSTRAINT_FALSE',), GAP, (SET_CHECK,), 1),
    ]
    identity = [
        Fixture('matching-arc-24', FIXTURES / 'area-arc-24', FIXTURES / 'area-arc-24/matching-intermediate.xtf', 2,
                'memory', reference_checks=reference_area('AreaArcBoundary.Data.Object.shape')),
        Fixture('different-support-24', FIXTURES / 'area-arc-24', FIXTURES / 'area-arc-24/different-intermediate.xtf', 2,
                'memory', ('GEOMETRY_BOUNDARY_MISMATCH',), OVERLAP, reference_area('AreaArcBoundary.Data.Object.shape'), 1),
        Fixture('matching-arc-radius-23', FIXTURES / 'area-radius-23', FIXTURES / 'area-radius-23/opposite-signed-radii.xtf', 2,
                'memory', reference_checks=reference_area('AreaBoundaryRadius.Data.Object.shape')),
    ]
    for version in (23, 24):
        folder = FIXTURES / f'area-elevation-{version}'
        for name, codes in (('matching-elevations', ()), ('different-elevations', ('GEOMETRY_BOUNDARY_MISMATCH',))):
            identity.append(Fixture(f'{name}-{version}', folder, folder / f'{name}.xtf', 2, 'memory',
                                    codes, OVERLAP if codes else '', exit_c=1 if codes else 0))
    so = surface_controls(main['so-buildings'],
                          'SO_AGI_Gebaeudeinformationen_Publikation_20250224.Gebaeude.Gebaeude')
    so += surface_controls(main['so-geology'], 'SO_AFU_Geologie_20200831.Geologie.Grundschicht')
    return native + gap + identity + so


def assess_c(output, fixture, exit_code):
    try:
        report = json.loads(output.read_text())
    except (ValueError, FileNotFoundError):
        return False, False, '', '', 'no JSON report'
    count = report.get('objects')
    completed = report.get('completed') is True and count == fixture.objects
    codes = {diagnostic.get('code', '') for diagnostic in report.get('diagnostics', ())}
    violations = report.get('violations', 0)
    checked = (bool(codes.intersection(fixture.codes)) and violations > 0) if fixture.codes else violations == 0
    expected = completed and checked and exit_code == fixture.exit_c and tuple(report.get('unchecked', ())) == fixture.unchecked
    return completed, expected, count, violations, ', '.join(sorted(codes) + report.get('unchecked', []))


def assess_i(stdout, stderr, fixture, exit_code):
    log = stderr.read_text() + stdout.read_text()
    observed_version = REFERENCE_VERSION in log and IOX_VERSION in log
    matches = re.findall(r'object count (\d+) \(structured elements', log)
    count = int(matches[0]) if len(matches) == 1 else ''
    done = '...validation done' in log
    failed = '...validation failed' in log
    errors = re.findall(r'(?m)^Error: .+', log)
    coverage = all(re.search(pattern, log) for pattern in fixture.reference_checks)
    remote_model = re.search(r'(?im)^Info: (?:lookup model .* in repository|ilifile) <https?://', log)
    skipped_check = re.search(r'(?i)(function .* not yet implemented|validation configuration check=off)', log)
    skipped_area = re.search(r'(?i)AREA topology of attribute .* not validated', log)
    completed = observed_version and count == fixture.objects and (done or failed) and not remote_model
    checked = (failed and exit_code != 0 and any(re.search(fixture.reference_error, error) for error in errors)
               if fixture.reference_error else done and exit_code == 0 and not errors)
    if 'SET_CONSTRAINT_FALSE' in fixture.codes:
        gap_errors = [error for error in errors if re.search(GAP, error)]
        constraint_errors = [error for error in errors if re.search(SET_FALSE, error)]
        checked = checked and len(gap_errors) == 1 and len(constraint_errors) == 1 and len(errors) == 2
        other_errors = [error for error in errors if error not in gap_errors and error not in constraint_errors]
        details = [*gap_errors, *constraint_errors, f'other errors ({len(other_errors)}):', *other_errors[:5]]
    else:
        details = list(errors[:10])
    expected = bool(completed and checked and coverage and not skipped_check
                    and (not skipped_area or fixture.local_topology_only))
    details.extend(re.findall(r'(?m)^Info: validate (?:AREA|set constraint) .+', log))
    for skipped in (skipped_check, skipped_area):
        if skipped:
            details.append(skipped.group(0))
    if remote_model:
        details.append(remote_model.group(0))
    return completed, expected, count, len(errors), ' | '.join(details)
