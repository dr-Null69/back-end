package com.example.anml.grpc;

import io.grpc.BindableService;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

public class GrpcServerLifecycle implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(GrpcServerLifecycle.class);

    private final int configuredPort;
    private final BindableService endpoint;
    private Server server;
    private volatile boolean running;

    public GrpcServerLifecycle(int configuredPort, BindableService endpoint) {
        this.configuredPort = configuredPort;
        this.endpoint = endpoint;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        try {
            server = ServerBuilder.forPort(configuredPort)
                    .addService(endpoint)
                    .build()
                    .start();
            running = true;
            log.info("gRPC-сервер каталогу запущено на порту {}", server.getPort());
        } catch (IOException ex) {
            throw new IllegalStateException("Не вдалося запустити gRPC-сервер на порту " + configuredPort, ex);
        }
    }

    @Override
    public synchronized void stop() {
        if (!running || server == null) {
            running = false;
            return;
        }
        server.shutdown();
        try {
            if (!server.awaitTermination(5, TimeUnit.SECONDS)) {
                server.shutdownNow();
            }
            log.info("gRPC-сервер каталогу зупинено");
        } catch (InterruptedException ex) {
            server.shutdownNow();
            Thread.currentThread().interrupt();
        } finally {
            running = false;
            server = null;
        }
    }

    @Override
    public synchronized boolean isRunning() {
        return running && server != null && !server.isTerminated();
    }

    public synchronized int getPort() {
        return server != null ? server.getPort() : configuredPort;
    }
}
