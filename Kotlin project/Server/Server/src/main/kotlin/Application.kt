package com.example

import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.*
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import kotlinx.serialization.json.Json
import kotlinx.coroutines.runBlocking

fun main(args: Array<String>) {
    io.ktor.server.netty.EngineMain.main(args)
}

fun Application.module() {
    install(ContentNegotiation) {
        json(Json { prettyPrint = true; isLenient = true })
    }

    // Initialize RabbitMQ
    runBlocking {
        RabbitManager.initialize()
    }

    // Configure auth
    configureAuth()

    // Configure routes
    configureRoutes()

    // Configure WebSockets
    configureSockets()

    // Cleanup on shutdown
    environment.monitor.subscribe(ApplicationStopping) {
        RabbitManager.close()
    }
}