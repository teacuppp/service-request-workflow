# Portfolio summary

**Service Request Workflow** is a single-application Java and React project for an internal support queue. The requester creates a ticket and tracks its progress. The administrator advances it through a small, explicit state machine. Ownership and permissions are enforced in the backend. Each successful transition records who changed it and when.

The strongest demonstration is a three-account walkthrough from a clean seed. Requester A creates a ticket. Requester B sees a separate list and receives 404 for A's detail and history. The administrator advances the ticket, receives 409 for a skipped state, and shows the resulting history. Restarting restores the demo seed.

The current offline build passed 353 backend tests, skipped four real-MySQL tests and passed four offline frontend tests. The in-memory LocalDemo completed 79 actual loopback HTTP requests and 66 additional assertions. Chrome automation remains 0/30 NOT RUN. Later user-attested Safari manual acceptance recorded 21 PASS, including desktop/mobile responsive checks; this is separate from automated testing. Real MySQL and TLS are NOT RUN, and production persistence remains NOT VERIFIED. See the [test matrix](../TESTING.md).
