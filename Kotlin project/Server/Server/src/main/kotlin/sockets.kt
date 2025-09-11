package com.example

import io.ktor.server.application.*
import io.ktor.server.auth.UserIdPrincipal
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.principal
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

fun Application.configureSockets() {
    install(WebSockets) {
        pingPeriod = 15.seconds
        timeout = 15.seconds
        maxFrameSize = Long.MAX_VALUE
        masking = false
    }

    routing {
        authenticate("auth-basic") {
            webSocket("/chat") {
                val principalName = call.principal<UserIdPrincipal>()?.name
                    ?: run {
                        close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Authentication required"))
                        return@webSocket
                    }

                send("[system] Welcome, $principalName!")

                // Launch coroutine to forward RabbitMQ messages to this WebSocket session
                val distributor = launch {
                    val messageReceiver = RabbitManager.subscribeToMessages()
                    for (message in messageReceiver) {
                        send(message.message)
                    }
                }

                // Handle incoming messages and publish them to RabbitMQ
                runCatching {
                    incoming.consumeEach { frame ->
                        if (frame is Frame.Text) {
                            val receivedText = frame.readText()
                            val messageResponse = MessageResponse("$principalName: $receivedText")
                            // Publish to RabbitMQ instead of local flow
                            RabbitManager.publishMessage(messageResponse)
                        }
                    }
                }.onFailure { exception ->
                    println("WebSocket exception: ${exception.localizedMessage}")
                }.also {
                    distributor.cancel()
                }
            }
        }
    }
}