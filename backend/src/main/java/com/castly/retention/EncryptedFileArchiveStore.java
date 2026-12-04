package com.castly.retention;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/** AES-256-GCM envelopes bind artifacts to their run ID. Files are write-once, owner-only. */
public final class EncryptedFileArchiveStore implements ArchiveEnvelopeStore {
 private final Path root;private final SecretKeySpec key;
 public EncryptedFileArchiveStore(Path root,byte[] key)throws IOException {
  if(key.length!=32)throw new IllegalArgumentException("A reviewed 256-bit archive key is required");
  this.root=root.toAbsolutePath().normalize();this.key=new SecretKeySpec(key.clone(),"AES");
  Files.createDirectories(this.root);
  if(Files.isSymbolicLink(this.root))throw new IOException("Archive directory must not be a symbolic link");
  if(Files.getFileStore(this.root).supportsFileAttributeView("posix"))Files.setPosixFilePermissions(this.root,PosixFilePermissions.fromString("rwx------"));
 }
 private Path path(UUID id){return root.resolve(id+".castly-aesgcm");}
 public byte[] putIfAbsent(UUID id,byte[] plain)throws IOException {
  if(plain.length>1048576)throw new IOException("Archive batch exceeds byte budget");
  Path target=path(id);if(Files.exists(target,LinkOption.NOFOLLOW_LINKS))return read(id);
  try {
   byte[] nonce=new byte[12];new SecureRandom().nextBytes(nonce);Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
   cipher.init(Cipher.ENCRYPT_MODE,key,new GCMParameterSpec(128,nonce));cipher.updateAAD(id.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
   byte[] body=cipher.doFinal(plain);byte[] envelope=ByteBuffer.allocate(4+12+body.length).putInt(1).put(nonce).put(body).array();
   Path temporary=Files.createTempFile(root,".archive-",".tmp");
   try {
    if(Files.getFileStore(root).supportsFileAttributeView("posix"))Files.setPosixFilePermissions(temporary,PosixFilePermissions.fromString("rw-------"));
    try(var channel=java.nio.channels.FileChannel.open(temporary,StandardOpenOption.WRITE)){var buffer=ByteBuffer.wrap(envelope);while(buffer.hasRemaining())channel.write(buffer);channel.force(true);}
    // Atomic hard-link publication cannot replace an existing artifact; a concurrent winner is verified.
    try{Files.createLink(target,temporary);}catch(FileAlreadyExistsException alreadyPresent){}
    return read(id);
   }finally{Files.deleteIfExists(temporary);}
  }catch(GeneralSecurityException error){throw new IOException("Archive encryption failed",error);}
 }
 public byte[] read(UUID id)throws IOException {
  Path p=path(id);if(Files.isSymbolicLink(p)||!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))throw new FileNotFoundException("Archive artifact unavailable");
  if(Files.size(p)>1048612)throw new IOException("Archive envelope exceeds byte budget");return Files.readAllBytes(p);
 }
 public byte[] decrypt(UUID id,byte[] envelope)throws IOException {
  try {
   if(envelope.length<32||envelope.length>1048612)throw new IOException("Invalid archive envelope");
   var input=ByteBuffer.wrap(envelope);if(input.getInt()!=1)throw new IOException("Unsupported archive envelope version");byte[] nonce=new byte[12];input.get(nonce);byte[] body=new byte[input.remaining()];input.get(body);
   Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,nonce));cipher.updateAAD(id.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));return cipher.doFinal(body);
  }catch(GeneralSecurityException error){throw new IOException("Archive integrity verification failed",error);}
 }
}
