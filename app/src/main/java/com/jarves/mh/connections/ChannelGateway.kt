package com.jarves.mh.connections

import com.jarves.mh.data.ApiKeyVault
import org.json.JSONObject
object ChannelGateway {
    fun send(c: Connection,vault: ApiKeyVault,text: String): String = send(c,{id -> vault.get(id)},text)
    fun send(c: Connection,credential: (String) -> String?,text: String): String {
        require(text.isNotBlank())
        val secret=credential(c.credentialId) ?: error("Save channel credential")
        val http=IntegrationClient(credential)
        val reply=when(c.kind) {
            "telegram" -> { require(c.model.isNotBlank()); http.request(c,"/bot$secret/sendMessage","POST",JSONObject().put("chat_id",c.model).put("text",text),false) }
            "slack", "discord" -> {
                IntegrationClient.validateEndpoint(secret)
                val host=java.net.URI(secret).host
                require(host==if(c.kind=="slack") "hooks.slack.com" else "discord.com")
                http.request(c.copy(endpoint=secret),method="POST",body=JSONObject().put(if(c.kind=="slack") "text" else "content",text),authenticated=false)
            }
            "whatsapp" -> {
                val split=c.model.split(':',limit=2); require(split.size==2)
                http.request(c,"/${java.net.URLEncoder.encode(split[0],"UTF-8")}/messages","POST",JSONObject().put("messaging_product","whatsapp").put("to",split[1]).put("type","text").put("text",JSONObject().put("body",text)))
            }
            else -> error("Unsupported channel")
        }
        if(c.kind=="slack") check(reply.optString("text")=="ok") { "Slack did not acknowledge delivery" }
        check(!reply.has("ok") || reply.optBoolean("ok")) { "Channel rejected message" }
        return "Message accepted by ${c.name}; recipient delivery is not confirmed"
    }
}
