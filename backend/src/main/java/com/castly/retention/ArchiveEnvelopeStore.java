package com.castly.retention;

import java.io.IOException;
import java.util.UUID;

/** Private encrypted artifact storage. Implementations must never expose plaintext or public links. */
public interface ArchiveEnvelopeStore {
 byte[] putIfAbsent(UUID runId, byte[] plaintext) throws IOException;
 byte[] read(UUID runId) throws IOException;
 byte[] decrypt(UUID runId, byte[] ciphertext) throws IOException;
}
