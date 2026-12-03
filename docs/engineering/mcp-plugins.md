# External MCP plugins

Settings → Plugins accepts a Streamable HTTP URL or JSON configuration. Import connects to the server, completes MCP initialization, and discovers its tool schemas. Import does not enable agent access or approve any tool.

```json
{
  "mcpServers": {
    "Documentation": {
      "url": "https://example.com/mcp",
      "headers": {"Authorization": "Bearer YOUR_SERVER_TOKEN"}
    }
  }
}
```

Use HTTPS. HTTP is allowed only for loopback development servers. Credentials belong in headers rather than URL user information. Headers are stored through the device vault; agent processes receive a separate scoped Kage token. Redirects are refused so those credentials are not forwarded to another endpoint. JSON import never runs a command or installs executable content.

Select a phone agent in the plugin's detail page, enable that plugin, then grant the individual tools it may call. Other agents and tools stay off. Turning a plugin or tool off affects the next invocation from an already running agent. Removing the plugin removes grants and saved header credentials. Refresh updates the discovered schemas; newly discovered tools default off. Grants for removed tool names are discarded.

The composer `@` menu adds an enabled plugin context chip. Sending the prompt rechecks access. A chip is guidance, and never grants permissions.

Agents discover enabled servers through `plugins.list`, inspect granted schemas with `plugins.tools` (`pluginId`), and invoke `plugins.call` (`pluginId`, `tool`, `arguments`). The phone authenticates the agent at its loopback MCP endpoint and checks both plugin and tool grants before forwarding the request. A plugin-only grant does not expose built-in app tools. Remote tool content is returned as the server supplied it; errors do not grant additional access.

## Transport boundaries

- Supports MCP POST JSON and SSE responses, initialization/session headers, and paginated tool discovery.
- Response and SSE input are bounded to 2,097,152 decoded characters; discovery is capped at 500 tools. Connection and read timeouts are finite.
- Legacy SSE GET endpoints and stdio command configurations are rejected. Use a server's Streamable HTTP endpoint.
- This is the phone loopback transport. Cloud PC CLI homes do not receive the phone token or server credentials.
- Pocketforge currently shares its underlying Claude runtime without a distinct authenticated plugin identity. Its external-plugin grant is disabled with an explanation until that identity can be carried through the runtime. The separate Claude Code, DeepSeek, Antigravity and PhoneCli identities are supported.
