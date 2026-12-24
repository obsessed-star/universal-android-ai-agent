# Zerage architecture

```mermaid
flowchart LR
    U[User command or saved workflow] --> P[Session and task scope]
    P --> R{Local Settings route?}
    R -->|Yes| L[Versioned Settings steps]
    R -->|Other authorized task| N[Accessibility tree and local OCR]
    N --> C[Privacy gate and optional cloud reasoning]
    C --> E[Validated tool and fresh target]
    L --> E
    E --> A[Android AccessibilityService]
    A --> V[Observe outcome]
    V --> M[Local run report]
```

Saved workflows store a version, ID, name and list of supported Android Settings sections. They omit coordinates, screen text and permissions. Import validates the fields and limits. Replay verifies every state, skips a destination already observed, and stops after an unresolved or user-corrected step.

A cloud task is scoped to the package selected at confirmation. The local executor verifies the current package and action. Known private apps and sensitive screens are blocked, and selected identifiers are redacted before provider dispatch. A package match alone does not establish that an element or destination is safe.

Run reports retain up to 20 entries with mode changes, results and request counts. Optional on-device approval research records retain normalized decisions, never the raw screen. They require consent in the workflow library and can be deleted or exported there.
