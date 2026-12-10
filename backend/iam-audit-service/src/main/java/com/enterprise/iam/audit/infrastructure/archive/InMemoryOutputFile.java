package com.enterprise.iam.audit.infrastructure.archive;

import org.apache.parquet.io.OutputFile;
import org.apache.parquet.io.PositionOutputStream;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Parquet {@link OutputFile} that buffers everything in memory. This avoids any
 * dependency on a Hadoop {@code FileSystem} (and therefore winutils on Windows),
 * letting the writer produce a self-contained byte array for upload.
 */
final class InMemoryOutputFile implements OutputFile {

    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private boolean streamOpen;

    @Override
    public PositionOutputStream create(long blockSizeHint) throws IOException {
        if (streamOpen) {
            throw new IOException("output stream already created");
        }
        streamOpen = true;
        return new PositionOutputStream() {
            @Override
            public void write(int b) {
                buffer.write(b);
            }

            @Override
            public void write(byte[] b, int off, int len) {
                buffer.write(b, off, len);
            }

            @Override
            public long getPos() {
                return buffer.size();
            }
        };
    }

    @Override
    public PositionOutputStream createOrOverwrite(long blockSizeHint) throws IOException {
        streamOpen = false;
        buffer.reset();
        return create(blockSizeHint);
    }

    @Override
    public boolean supportsBlockSize() {
        return false;
    }

    @Override
    public long defaultBlockSize() {
        return 0L;
    }

    byte[] toByteArray() {
        try {
            buffer.flush();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return buffer.toByteArray();
    }
}
