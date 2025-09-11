package com.example

import com.rabbitmq.client.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString

object RabbitManager {
    private const val EXCHANGE_NAME = "chat_exchange"
    private const val ROUTING_KEY = "chat.message"

    private lateinit var connection: Connection
    private lateinit var channel: com.rabbitmq.client.Channel
    private val messageChannel = Channel<MessageResponse>(Channel.UNLIMITED)

    suspend fun initialize() {
        withContext(Dispatchers.IO) {
            val factory = ConnectionFactory().apply {
                host = "localhost"
                port = 5672
                username = "guest"
                password = "guest"
            }

            connection = factory.newConnection()
            channel = connection.createChannel()

            // Declare exchange
            channel.exchangeDeclare(EXCHANGE_NAME, BuiltinExchangeType.FANOUT, true)

            startConsumer()
        }
    }

    private fun startConsumer() {
        // Create temporary queue for consuming messages
        val queueName = channel.queueDeclare("", false, true, true, null).queue
        channel.queueBind(queueName, EXCHANGE_NAME, "")

        val consumer = object : DefaultConsumer(channel) {
            override fun handleDelivery(
                consumerTag: String?,
                envelope: Envelope?,
                properties: AMQP.BasicProperties?,
                body: ByteArray?
            ) {
                body?.let {
                    try {
                        val messageResponse = Json.decodeFromString<MessageResponse>(String(it))
                        // Send to coroutine channel for WebSocket distribution
                        messageChannel.trySend(messageResponse)
                    } catch (e: Exception) {
                        println("Error deserializing message: ${e.message}")
                    }
                }
            }
        }

        channel.basicConsume(queueName, true, consumer)
    }

    suspend fun publishMessage(messageResponse: MessageResponse) {
        withContext(Dispatchers.IO) {
            val messageJson = Json.encodeToString(messageResponse)
            channel.basicPublish(EXCHANGE_NAME, ROUTING_KEY, null, messageJson.toByteArray())
        }
    }

    suspend fun subscribeToMessages(): kotlinx.coroutines.channels.ReceiveChannel<MessageResponse> {
        return messageChannel
    }

    fun close() {
        runCatching {
            channel.close()
            connection.close()
        }
    }
}