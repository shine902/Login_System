package com.shine902.entry.service.ocr;

import com.shine902.entry.common.ApiException;
import com.shine902.entry.config.AppProperties;
import com.shine902.entry.dto.OcrResult;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalOcrClientTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private LocalOcrClient startServer(int status, String jsonBody, int maxConcurrency) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ocr/id-card", exchange -> {
            byte[] reqBytes = exchange.getRequestBody().readAllBytes();
            assertThat(new String(reqBytes, StandardCharsets.UTF_8)).contains("name=\"file\"");
            byte[] resp = jsonBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(status, resp.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(resp);
            }
        });
        server.start();

        AppProperties props = new AppProperties();
        props.getOcr().getLocal().setEndpoint("http://127.0.0.1:" + server.getAddress().getPort() + "/ocr/id-card");
        props.getOcr().getLocal().setConnectTimeout(Duration.ofSeconds(2));
        props.getOcr().getLocal().setReadTimeout(Duration.ofSeconds(3));
        props.getOcr().getLocal().setMaxConcurrency(maxConcurrency);
        return new LocalOcrClient(props);
    }

    @Test
    void returnsValidatedNameAndIdCard() throws Exception {
        LocalOcrClient client = startServer(200,
                "{\"name\":\" 张三 \",\"idCardNo\":\"11010519491231002x\"}", 2);

        OcrResult result = client.recognize(new byte[]{(byte) 0x89, 'P', 'N', 'G'}, "card.png", "image/png");
        assertThat(result.name()).isEqualTo("张三");
        assertThat(result.idCardNo()).isEqualTo("11010519491231002X");
    }

    @Test
    void discardsInvalidIdCardButKeepsRecognizedName() throws Exception {
        LocalOcrClient client = startServer(200,
                "{\"name\":\"李四\",\"idCardNo\":\"110105194912310021\"}", 2);

        OcrResult result = client.recognize(new byte[]{(byte) 0x89, 'P', 'N', 'G'}, "card.png", "image/png");
        assertThat(result.name()).isEqualTo("李四");
        assertThat(result.idCardNo()).isEmpty();
    }

    @Test
    void rejectsWhenNeitherFieldRecognized() throws Exception {
        LocalOcrClient client = startServer(200,
                "{\"name\":\"\",\"idCardNo\":\"\"}", 2);

        assertThatThrownBy(() -> client.recognize(new byte[]{(byte) 0x89, 'P', 'N', 'G'}, "card.png", "image/png"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getCode())
                .isEqualTo(40006);
    }

    @Test
    void translatesSidecarServerErrorToServiceUnavailable() throws Exception {
        LocalOcrClient client = startServer(500, "{\"detail\":\"boom\"}", 2);

        assertThatThrownBy(() -> client.recognize(new byte[]{(byte) 0x89, 'P', 'N', 'G'}, "card.png", "image/png"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getCode())
                .isEqualTo(50303);
    }

    @Test
    void rejectsExcessConcurrencyImmediately() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ocr/id-card", exchange -> {
            exchange.getRequestBody().readAllBytes();
            entered.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] resp = "{\"name\":\"王五\",\"idCardNo\":\"11010519491231002X\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(resp);
            }
        });
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();

        AppProperties props = new AppProperties();
        props.getOcr().getLocal().setEndpoint("http://127.0.0.1:" + server.getAddress().getPort() + "/ocr/id-card");
        props.getOcr().getLocal().setMaxConcurrency(1);
        LocalOcrClient client = new LocalOcrClient(props);

        ExecutorService pool = Executors.newSingleThreadExecutor();
        AtomicReference<OcrResult> firstResult = new AtomicReference<>();
        Future<?> first = pool.submit(() -> firstResult.set(
                client.recognize(new byte[]{(byte) 0x89, 'P', 'N', 'G'}, "card.png", "image/png")));

        assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();
        assertThatThrownBy(() -> client.recognize(new byte[]{(byte) 0x89, 'P', 'N', 'G'}, "card.png", "image/png"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getCode())
                .isEqualTo(50304);

        release.countDown();
        first.get(3, TimeUnit.SECONDS);
        pool.shutdown();
        assertThat(firstResult.get().name()).isEqualTo("王五");
    }
}
