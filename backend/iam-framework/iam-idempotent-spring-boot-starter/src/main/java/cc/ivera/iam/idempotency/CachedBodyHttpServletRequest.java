package cc.ivera.iam.idempotency;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * 缓存请求体，供哈希计算与下游重复读取。仅适用于受保护的小型 JSON 命令请求，
 * 不得用于流式/多部分上传路径（由各服务的 paths 配置保证）。
 */
final class CachedBodyHttpServletRequest extends HttpServletRequestWrapper {

    static final int MAX_CACHED_BODY_BYTES = 1024 * 1024; // 1 MiB ceiling for JSON command payloads (DEF-122)

    private final byte[] cachedBody;

    CachedBodyHttpServletRequest(HttpServletRequest request) throws IOException {
        super(request);
        byte[] raw = request.getInputStream().readNBytes(MAX_CACHED_BODY_BYTES + 1);
        if (raw.length > MAX_CACHED_BODY_BYTES) {
            throw new PayloadTooLargeException(
                    "Idempotent command body exceeds maximum limit of " + MAX_CACHED_BODY_BYTES + " bytes");
        }
        this.cachedBody = raw;
    }

    static final class PayloadTooLargeException extends RuntimeException {
        PayloadTooLargeException(String message) {
            super(message);
        }
    }

    byte[] cachedBody() {
        return cachedBody;
    }

    @Override
    public ServletInputStream getInputStream() {
        ByteArrayInputStream source = new ByteArrayInputStream(cachedBody);
        return new ServletInputStream() {
            @Override
            public boolean isFinished() {
                return source.available() == 0;
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setReadListener(ReadListener readListener) {
                throw new UnsupportedOperationException();
            }

            @Override
            public int read() {
                return source.read();
            }
        };
    }

    @Override
    public BufferedReader getReader() {
        String encoding = getCharacterEncoding();
        Charset charset = encoding == null ? StandardCharsets.UTF_8 : Charset.forName(encoding);
        return new BufferedReader(new InputStreamReader(new ByteArrayInputStream(cachedBody), charset));
    }
}
