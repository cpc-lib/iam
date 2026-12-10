package com.enterprise.iam.audit.infrastructure.archive;

import org.apache.parquet.io.InputFile;
import org.apache.parquet.io.SeekableInputStream;

import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Test-only Parquet {@link InputFile} over an in-memory byte array, so the
 * round-trip test can read back bytes written by {@link InMemoryOutputFile}
 * without touching the filesystem.
 */
final class ByteArrayInputFile implements InputFile {

    private final byte[] data;

    ByteArrayInputFile(byte[] data) {
        this.data = data;
    }

    @Override
    public long getLength() {
        return data.length;
    }

    @Override
    public SeekableInputStream newStream() {
        return new SeekableInputStream() {
            private int pos;

            @Override
            public int read() {
                if (pos >= data.length) {
                    return -1;
                }
                return data[pos++] & 0xFF;
            }

            @Override
            public int read(byte[] b, int off, int len) {
                if (pos >= data.length) {
                    return -1;
                }
                int n = Math.min(len, data.length - pos);
                System.arraycopy(data, pos, b, off, n);
                pos += n;
                return n;
            }

            @Override
            public long getPos() {
                return pos;
            }

            @Override
            public void seek(long newPos) {
                pos = (int) newPos;
            }

            @Override
            public void readFully(byte[] bytes) throws IOException {
                readFully(bytes, 0, bytes.length);
            }

            @Override
            public void readFully(byte[] bytes, int start, int len) throws IOException {
                int read = 0;
                while (read < len) {
                    int r = read(bytes, start + read, len - read);
                    if (r < 0) {
                        throw new EOFException();
                    }
                    read += r;
                }
            }

            @Override
            public int read(ByteBuffer buf) throws IOException {
                int len = buf.remaining();
                if (len == 0) {
                    return 0;
                }
                byte[] tmp = new byte[len];
                int n = read(tmp, 0, len);
                if (n > 0) {
                    buf.put(tmp, 0, n);
                }
                return n;
            }

            @Override
            public void readFully(ByteBuffer buf) throws IOException {
                int len = buf.remaining();
                byte[] tmp = new byte[len];
                readFully(tmp);
                buf.put(tmp);
            }
        };
    }
}
