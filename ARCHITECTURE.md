# Architecture
Browser → /api/chat (SSE) → agent loop → MCP dispatcher (Mcp.java) → Core.java → H2. REST routes call the same Core.java.

- **Confirmation id is in code**: a model can be talked into anything. The id is per user, expires in 5 minutes, is single use and is tied to the exact cart.
- **Waiting for yes**: Genie blocks place_order unless the previous turn previewed and this message is a plain yes. External MCP clients are responsible for their own user consent; the server cannot see it.
- **Above ₹2,000**: the first place_order is refused; a second with confirm_high_value is needed.
- **Allergens and diet**: filtered from search and menus, rechecked at add, preview and place.
- **Injection**: restaurant and dish descriptions are never stored or sent to the model. Names are still untrusted text.
- **Ask or act**: ask one question only when readings lead to clearly different orders.

Limits: chat history is in memory; no rate limiting; /api/eval/token is open because the contract needs it.
