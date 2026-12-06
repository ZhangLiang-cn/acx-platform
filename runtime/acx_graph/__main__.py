"""Versioned stdin/stdout protocol for ACX cognitive routing; no tools or IO nodes."""
import json
import sys
from typing import Literal, TypedDict

from langgraph.graph import END, START, StateGraph

VERSION = 1
MAX_INPUT = 4096
ACTIONS = ("GENERATE", "CALCULATE", "FINISH", "REVIEW", "ESCALATE")
FLAGS = (
    "arithmeticEligible", "review", "adaptiveReflection", "allowEscalation",
    "exceedsBudget", "invalidOutput", "missingEvidence", "highComplexity",
)
Phase = Literal["ENTRY", "DRAFT"]
Action = Literal["GENERATE", "CALCULATE", "FINISH", "REVIEW", "ESCALATE"]


class State(TypedDict):
    phase: Phase
    arithmeticEligible: bool
    review: bool
    adaptiveReflection: bool
    allowEscalation: bool
    exceedsBudget: bool
    invalidOutput: bool
    missingEvidence: bool
    highComplexity: bool
    action: Action
    reason: str | None


def branch(state: State) -> str:
    if state["phase"] == "ENTRY":
        return "calculate" if state["arithmeticEligible"] else "generate"
    needs_revision = state["exceedsBudget"] or state["invalidOutput"] or state["missingEvidence"]
    if state["allowEscalation"]:
        return "escalate" if needs_revision else "finish"
    if state["review"] or (state["adaptiveReflection"] and (needs_revision or state["highComplexity"])):
        return "review"
    return "finish"


def review_reason(state: State) -> str | None:
    if not state["adaptiveReflection"]:
        return None
    for flag, reason in (
        ("exceedsBudget", "OUTPUT_BUDGET"),
        ("invalidOutput", "INVALID_OUTPUT"),
        ("missingEvidence", "MISSING_EVIDENCE"),
        ("highComplexity", "HIGH_COMPLEXITY"),
    ):
        if state[flag]:
            return reason
    return None


def _node(action: str):
    def terminal(state: State):
        return {"action": action, "reason": review_reason(state) if action == "REVIEW" else None}
    return terminal


_builder = StateGraph(State)
for _action in ACTIONS:
    _builder.add_node(_action.lower(), _node(_action))
    _builder.add_edge(_action.lower(), END)
_builder.add_conditional_edges(START, branch, {action.lower(): action.lower() for action in ACTIONS})
GRAPH = _builder.compile()


def decide(document: dict) -> dict:
    if not isinstance(document, dict) or set(document) != {"version", "phase", *FLAGS}:
        raise ValueError("invalid decision envelope")
    if type(document["version"]) is not int or document["version"] != VERSION:
        raise ValueError("unsupported decision protocol")
    if document["phase"] not in ("ENTRY", "DRAFT") or any(type(document[key]) is not bool for key in FLAGS):
        raise ValueError("invalid decision arguments")
    if document["allowEscalation"] and (document["review"] or document["adaptiveReflection"]):
        raise ValueError("escalation and review cannot be combined")
    state = GRAPH.invoke({key: document[key] for key in ("phase", *FLAGS)}, {"recursion_limit": 4})
    return {"version": VERSION, "action": state["action"], "reason": state["reason"]}


def main() -> int:
    try:
        raw = sys.stdin.buffer.read(MAX_INPUT + 1)
        if len(raw) > MAX_INPUT:
            raise ValueError("decision envelope too large")
        response = decide(json.loads(raw))
    except (ValueError, TypeError):
        print("ACX_INVALID_DECISION", file=sys.stderr)
        return 2
    print(json.dumps(response, separators=(",", ":")))
    return 0


if __name__ == "__main__":
    sys.exit(main())
