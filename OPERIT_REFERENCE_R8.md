# Operit tool-layer review for Lunaxy R8

R8 reviewed Operit's `AIToolHandler`, `ToolRegistration`, `ToolExecutionManager` and `ToolPermissionSystem`.

Useful design ideas observed:

1. Central tool registry rather than tools scattered across UI.
2. Tool lifecycle events (`requested / permission / started / result / error / finished`) are separate from the chat UI.
3. Parameters are validated before execution.
4. Permission policy is centralized instead of being implemented ad-hoc inside each screen.
5. Results are aggregated in original invocation order even when some tools can run concurrently.
6. Tool execution errors become structured tool results instead of crashing the conversation loop.

Lunaxy R8 deliberately does not migrate these systems into R5. R5 is currently the known-good reliability baseline. The only idea adopted in R8 is separation of execution from presentation: R5's existing callbacks remain the source of truth, while AgentPanel renders them with the new Lattice status and iOS-style UI.

If a later experimental branch wants deeper Operit-style changes, it should be a separate Beta line with toolchain A/B tests rather than being mixed into the R5 stable path.
