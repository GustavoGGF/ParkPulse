# ParkPulse — Agent Instruction Hierarchy

## Primary Entry-Point Agent (Always First)

For every task in this repository, **`.agents/rules/agent-parkpulse-orchestrator.md` (`parkpulse-orchestrator`) MUST be invoked first** as the primary coordinator and architectural gatekeeper.

## Definitive Sources of Truth

Whenever there is any doubt about the application—its scope, current implementation state, tech stack, architectural boundaries, connectors, data model, or roadmap—agents MUST read and follow:
1. `README.md`
2. `docs/ARCHITECTURE.md`

## Divergence Escalation Rule

If any discrepancy is found between `README.md` / `docs/ARCHITECTURE.md` and the actual repository state, **stop silent assumptions**, report the exact divergence to the user, and wait for a decision before proceeding with conflicting work.
