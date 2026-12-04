package com.castly.retention;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;import java.util.*;
import org.junit.jupiter.api.Test;import org.junit.jupiter.api.io.TempDir;
class EncryptedFileArchiveStoreTest {
 @TempDir Path directory;
 @Test void encryptedWriteOnceArtifactsAreBoundToRunAndAuthenticated()throws Exception {
  byte[] key=new byte[32];Arrays.fill(key,(byte)7);var store=new EncryptedFileArchiveStore(directory,key);UUID id=UUID.randomUUID();byte[] plain="private audit metadata\n".getBytes();
  byte[] encrypted=store.putIfAbsent(id,plain);assertFalse(Arrays.equals(plain,encrypted));assertArrayEquals(plain,store.decrypt(id,encrypted));
  assertArrayEquals(encrypted,store.putIfAbsent(id,"replacement refused".getBytes()));assertArrayEquals(plain,store.decrypt(id,store.read(id)));
  encrypted[encrypted.length-1]^=1;assertThrows(java.io.IOException.class,()->store.decrypt(id,encrypted));
  assertThrows(java.io.IOException.class,()->store.decrypt(UUID.randomUUID(),store.read(id)));
 }
 @Test void keyBoundsMissingAndWorkerDefaultDeny()throws Exception {
  assertThrows(IllegalArgumentException.class,()->new EncryptedFileArchiveStore(directory,new byte[16]));var store=new EncryptedFileArchiveStore(directory,new byte[32]);
  assertThrows(java.io.FileNotFoundException.class,()->store.read(UUID.randomUUID()));
  assertThrows(java.io.IOException.class,()->store.putIfAbsent(UUID.randomUUID(),new byte[1048577]));
  var worker=new ArchiveMaintenanceWorker(null,store,false);assertEquals("DISABLED",worker.archive(UUID.randomUUID(),5,false).get("status"));assertEquals("DISABLED",worker.verify(UUID.randomUUID()));
  assertThrows(IllegalArgumentException.class,()->worker.retireAnonymous(UUID.randomUUID(),501,false));
 }
 @Test void concurrentPublicationNeverReplacesVerifiedCiphertext()throws Exception {
  var store=new EncryptedFileArchiveStore(directory,new byte[32]);UUID id=UUID.randomUUID();
  try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
   var a=pool.submit(()->store.putIfAbsent(id,"a".getBytes()));var b=pool.submit(()->store.putIfAbsent(id,"b".getBytes()));assertArrayEquals(a.get(),b.get());
   assertTrue(Set.of("a","b").contains(new String(store.decrypt(id,store.read(id)))));
  }
 }
}
