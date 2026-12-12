import pytest

from ml.catalogue import METRICS, SOURCES, Direction, adjust_sign


def _schema_rules(schema):
    return {
        r["if"]["properties"]["metric"]["const"]: r["then"]["properties"]
        for r in schema["allOf"]
        if "metric" in r["if"]["properties"]
    }


def test_metric_names_match_schema_in_order(metric_schema):
    assert list(METRICS) == metric_schema["properties"]["metric"]["enum"]


def test_sources_match_schema(metric_schema):
    assert list(SOURCES) == metric_schema["properties"]["source"]["enum"]


def test_source_unit_window_match_schema(metric_schema):
    rules = _schema_rules(metric_schema)
    for name, spec in METRICS.items():
        rule = rules[name]
        assert rule["source"]["const"] == spec.source, name
        assert rule["unit"]["const"] == spec.unit, name
        windows = rule["window"].get("enum") or [rule["window"]["const"]]
        assert tuple(windows) == spec.windows, name


def test_every_source_has_metrics():
    assert {m.source for m in METRICS.values()} == set(SOURCES)


@pytest.mark.parametrize(
    "direction,z,expected",
    [
        (Direction.HIGHER_BETTER, -2.0, -2.0),
        (Direction.HIGHER_BETTER, 2.0, 2.0),
        (Direction.HIGHER_WORSE, 2.0, -2.0),
        (Direction.HIGHER_WORSE, -2.0, 2.0),
        (Direction.DEVIATION, 2.0, -2.0),
        (Direction.DEVIATION, -2.0, -2.0),
    ],
)
def test_adjust_sign_makes_negative_worse(direction, z, expected):
    assert adjust_sign(z, direction) == expected


def test_contract_directions_spot_check():
    assert METRICS["flight_time_median_ms"].direction is Direction.HIGHER_WORSE
    assert METRICS["steps"].direction is Direction.HIGHER_BETTER
    assert METRICS["sleep_duration_min"].direction is Direction.DEVIATION
    assert METRICS["time_at_home_ratio"].direction is Direction.HIGHER_WORSE
