\---

name: systematic-debugging

description: Use when encountering any bug, test failure, or unexpected behavior, before proposing fixes

\---



\# Systematic Debugging



\## Overview



\*\*Core principle:\*\* ALWAYS find root cause before attempting fixes. Symptom fixes are failure.



\*\*Violating the letter of this process is violating the spirit of debugging.\*\*



\## The Iron Law



```

NO FIXES WITHOUT ROOT CAUSE INVESTIGATION FIRST

```



If you haven't completed Phase 1, you cannot propose fixes.



\## When to Use



Use for ANY technical issue:

\- Test failures

\- Bugs in production

\- Unexpected behavior

\- Performance problems

\- Build failures

\- Integration issues



\*\*Use this ESPECIALLY when:\*\*

\- Under time pressure (emergencies make guessing tempting)

\- "Just one quick fix" seems obvious

\- You've already tried multiple fixes

\- Previous fix didn't work

\- You don't fully understand the issue



\*\*Don't skip when:\*\*

\- Issue seems simple (simple bugs have root causes too)

\- You're in a hurry (rushing guarantees rework)

\- Manager wants it fixed NOW (systematic is faster than thrashing)



\## The Four Phases



You MUST complete each phase before proceeding to the next.



\### Phase 1: Root Cause Investigation



\*\*BEFORE attempting ANY fix:\*\*



1\. \*\*Read Error Messages Carefully\*\*

&#x20;  - Don't skip past errors or warnings

&#x20;  - They often contain the exact solution

&#x20;  - Read stack traces completely

&#x20;  - Note line numbers, file paths, error codes



2\. \*\*Reproduce Consistently\*\*

&#x20;  - Can you trigger it reliably?

&#x20;  - What are the exact steps?

&#x20;  - Does it happen every time?

&#x20;  - If not reproducible → gather more data, don't guess



3\. \*\*Check Recent Changes\*\*

&#x20;  - What changed that could cause this?

&#x20;  - Git diff, recent commits

&#x20;  - New dependencies, config changes

&#x20;  - Environmental differences



4\. \*\*Gather Evidence in Multi-Component Systems\*\*



&#x20;  \*\*WHEN system has multiple components (CI → build → signing, API → service → database):\*\*



&#x20;  \*\*BEFORE proposing fixes, add diagnostic instrumentation:\*\*

&#x20;  ```

&#x20;  For EACH component boundary:

&#x20;    - Log what data enters component

&#x20;    - Log what data exits component

&#x20;    - Verify environment/config propagation

&#x20;    - Check state at each layer



&#x20;  Run once to gather evidence showing WHERE it breaks

&#x20;  THEN analyze evidence to identify failing component

&#x20;  THEN investigate that specific component

&#x20;  ```



&#x20;  \*\*Example (multi-layer system):\*\*

&#x20;  ```bash

&#x20;  # Layer 1: Workflow

&#x20;  echo "=== Secrets available in workflow: ==="

&#x20;  echo "IDENTITY: $(\[ -n "${IDENTITY:-}" ] \&\& echo SET || echo UNSET)"



&#x20;  # Layer 2: Build script

&#x20;  echo "=== Env vars in build script: ==="

&#x20;  printenv IDENTITY >/dev/null 2>\&1 \&\& echo "IDENTITY in environment" || echo "IDENTITY not in environment"



&#x20;  # Layer 3: Signing script

&#x20;  echo "=== Keychain state: ==="

&#x20;  security list-keychains

&#x20;  security find-identity -v



&#x20;  # Layer 4: Actual signing

&#x20;  codesign --sign "$IDENTITY" --verbose=4 "$APP"

&#x20;  ```



&#x20;  \*\*This reveals:\*\* Which layer fails (secrets → workflow ✓, workflow → build ✗)



5\. \*\*Trace Data Flow\*\*



&#x20;  \*\*WHEN error is deep in call stack:\*\*



&#x20;  See `root-cause-tracing.md` in this directory for the complete backward tracing technique.



&#x20;  \*\*Quick version:\*\*

&#x20;  - Where does bad value originate?

&#x20;  - What called this with bad value?

&#x20;  - Keep tracing up until you find the source

&#x20;  - Fix at source, not at symptom



\### Phase 2: Pattern Analysis



\*\*Find the pattern before fixing:\*\*



1\. \*\*Find Working Examples\*\*

&#x20;  - Locate similar working code in same codebase

&#x20;  - What works that's similar to what's broken?



2\. \*\*Compare Against References\*\*

&#x20;  - If implementing pattern, read reference implementation COMPLETELY

&#x20;  - Don't skim - read every line

&#x20;  - Understand the pattern fully before applying



3\. \*\*Identify Differences\*\*

&#x20;  - What's different between working and broken?

&#x20;  - List every difference, however small

&#x20;  - Don't assume "that can't matter"



4\. \*\*Understand Dependencies\*\*

&#x20;  - What other components does this need?

&#x20;  - What settings, config, environment?

&#x20;  - What assumptions does it make?



\### Phase 3: Hypothesis and Testing



\*\*Scientific method:\*\*



1\. \*\*Form Single Hypothesis\*\*

&#x20;  - State clearly: "I think X is the root cause because Y"

&#x20;  - Write it down

&#x20;  - Be specific, not vague



2\. \*\*Test Minimally\*\*

&#x20;  - Make the SMALLEST possible change to test hypothesis

&#x20;  - One variable at a time

&#x20;  - Don't fix multiple things at once



3\. \*\*Verify Before Continuing\*\*

&#x20;  - Did it work? Yes → Phase 4

&#x20;  - Didn't work? Form NEW hypothesis

&#x20;  - DON'T add more fixes on top



4\. \*\*When You Don't Know\*\*

&#x20;  - Say "I don't understand X"

&#x20;  - Don't pretend to know

&#x20;  - Ask for help

&#x20;  - Research more



\### Phase 4: Implementation



\*\*Fix the root cause, not the symptom:\*\*



1\. \*\*Create Failing Test Case\*\*

&#x20;  - Simplest possible reproduction

&#x20;  - Automated test if possible

&#x20;  - One-off test script if no framework

&#x20;  - MUST have before fixing

&#x20;  - Use the `superpowers:test-driven-development` skill for writing proper failing tests



2\. \*\*Implement Single Fix\*\*

&#x20;  - Address the root cause identified

&#x20;  - ONE change at a time

&#x20;  - No "while I'm here" improvements

&#x20;  - No bundled refactoring



3\. \*\*Verify Fix\*\*

&#x20;  - Test passes now?

&#x20;  - No other tests broken?

&#x20;  - Issue actually resolved?

&#x20;  - Use the `superpowers:verification-before-completion` skill before claiming success



4\. \*\*If Fix Doesn't Work\*\*

&#x20;  - STOP

&#x20;  - Count: How many fixes have you tried?

&#x20;  - If < 3: Return to Phase 1, re-analyze with new information

&#x20;  - \*\*If ≥ 3: STOP and question the architecture (step 5 below)\*\*

&#x20;  - DON'T attempt Fix #4 without architectural discussion



5\. \*\*If 3+ Fixes Failed: Question Architecture\*\*



&#x20;  \*\*Pattern indicating architectural problem:\*\*

&#x20;  - Each fix reveals new shared state/coupling/problem in different place

&#x20;  - Fixes require "massive refactoring" to implement

&#x20;  - Each fix creates new symptoms elsewhere



&#x20;  \*\*STOP and question fundamentals:\*\*

&#x20;  - Is this pattern fundamentally sound?

&#x20;  - Are we "sticking with it through sheer inertia"?

&#x20;  - Should we refactor architecture vs. continue fixing symptoms?



&#x20;  \*\*Discuss with your human partner before attempting more fixes\*\*



&#x20;  This is NOT a failed hypothesis - this is a wrong architecture.



\## Red Flags - STOP and Follow Process



If you catch yourself thinking:

\- "Quick fix for now, investigate later"

\- "Just try changing X and see if it works"

\- "Add multiple changes, run tests"

\- "Skip the test, I'll manually verify"

\- "It's probably X, let me fix that"

\- "I don't fully understand but this might work"

\- "Pattern says X but I'll adapt it differently"

\- "Here are the main problems: \[lists fixes without investigation]"

\- Proposing solutions before tracing data flow

\- \*\*"One more fix attempt" (when already tried 2+)\*\*

\- \*\*Each fix reveals new problem in different place\*\*



\*\*ALL of these mean: STOP. Return to Phase 1.\*\*



\*\*If 3+ fixes failed:\*\* Question the architecture (see Phase 4, step 5)



\## your human partner's Signals You're Doing It Wrong



\*\*Watch for these redirections:\*\*

\- "Is that not happening?" - You assumed without verifying

\- "Will it show us...?" - You should have added evidence gathering

\- "Stop guessing" - You're proposing fixes without understanding

\- "Ultra-think this" - Question fundamentals, not just symptoms

\- "We're stuck?" (frustrated) - Your approach isn't working



\*\*When you see these:\*\* STOP. Return to Phase 1.



\## Common Rationalizations



| Excuse | Reality |

|--------|---------|

| "Issue is simple, don't need process" | Simple issues have root causes too. Process is fast for simple bugs. |

| "Emergency, no time for process" | Systematic debugging is FASTER than guess-and-check thrashing. |

| "Just try this first, then investigate" | First fix sets the pattern. Do it right from the start. |

| "I'll write test after confirming fix works" | Untested fixes don't stick. Test first proves it. |

| "Multiple fixes at once saves time" | Can't isolate what worked. Causes new bugs. |

| "Reference too long, I'll adapt the pattern" | Partial understanding guarantees bugs. Read it completely. |

| "I see the problem, let me fix it" | Seeing symptoms ≠ understanding root cause. |

| "One more fix attempt" (after 2+ failures) | 3+ failures = architectural problem. Question pattern, don't fix again. |



\## Quick Reference



| Phase | Key Activities | Success Criteria |

|-------|---------------|------------------|

| \*\*1. Root Cause\*\* | Read errors, reproduce, check changes, gather evidence | Understand WHAT and WHY |

| \*\*2. Pattern\*\* | Find working examples, compare | Identify differences |

| \*\*3. Hypothesis\*\* | Form theory, test minimally | Confirmed or new hypothesis |

| \*\*4. Implementation\*\* | Create test, fix, verify | Bug resolved, tests pass |



\## When Process Reveals "No Root Cause"



If systematic investigation reveals issue is truly environmental, timing-dependent, or external:



1\. You've completed the process

2\. Document what you investigated

3\. Implement appropriate handling (retry, timeout, error message)

4\. Add monitoring/logging for future investigation



\*\*But:\*\* 95% of "no root cause" cases are incomplete investigation.



\## Supporting Techniques



These techniques are part of systematic debugging and available in this directory:



\- \*\*`root-cause-tracing.md`\*\* - Trace bugs backward through call stack to find original trigger

\- \*\*`defense-in-depth.md`\*\* - Add validation at multiple layers after finding root cause

\- \*\*`condition-based-waiting.md`\*\* - Replace arbitrary timeouts with condition polling

