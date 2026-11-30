#!/usr/bin/env python3
"""Fail CI if a database integration suite was skipped or its report is absent."""
from pathlib import Path
import xml.etree.ElementTree as ET
import sys

ROOT = Path(__file__).resolve().parents[1]
reports = ROOT / "target" / "surefire-reports"
expected = [
    "cn.acx.context.ContextRevisionDatabaseTest",
    "cn.acx.evaluation.EvaluationBatchDatabaseTest",
    "cn.acx.evaluation.ModelEvaluationEvidenceDatabaseTest",
    "cn.acx.skill.SkillDatabaseTest",
    "cn.acx.task.TaskDatabaseTest",
    "cn.acx.mcp.McpRuntimeGateDatabaseTest",
    "cn.acx.model.OllamaPullJournalDatabaseTest",
]

def main():
    errors = []
    total = 0
    for name in expected:
        path = reports / f"TEST-{name}.xml"
        if not path.is_file():
            errors.append(f"{name}: missing report")
            continue
        suite = ET.parse(path).getroot()
        tests = int(suite.attrib["tests"])
        skipped = int(suite.attrib["skipped"])
        failures = int(suite.attrib["failures"])
        errors_count = int(suite.attrib["errors"])
        if tests < 1 or skipped or failures or errors_count:
            errors.append(f"{name}: tests={tests}, skipped={skipped}, failures={failures}, errors={errors_count}")
        else:
            total += tests
            print(f"PASS {name}: {tests} tests")
    if errors:
        print("\n".join(errors), file=sys.stderr)
        return 1
    print(f"Database integration gate: {total} tests passed")
    return 0

if __name__ == "__main__":
    sys.exit(main())
