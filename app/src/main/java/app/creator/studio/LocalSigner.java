package app.creator.studio;

import android.security.keystore.*;
import java.math.BigInteger;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import javax.security.auth.x500.X500Principal;

final class LocalSigner {
  final PrivateKey key;
  final X509Certificate cert;

  private LocalSigner(PrivateKey k, X509Certificate c) {
    key = k;
    cert = c;
  }

  static synchronized LocalSigner open() throws Exception {
    final String alias = "creator-wrapper-signing-v1";
    KeyStore store = KeyStore.getInstance("AndroidKeyStore");
    store.load(null);
    if (!store.containsAlias(alias)) {
      Calendar until = Calendar.getInstance();
      until.add(Calendar.YEAR, 30);
      KeyPairGenerator gen =
          KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore");
      gen.initialize(
          new KeyGenParameterSpec.Builder(
                  alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
              .setKeySize(2048)
              .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
              .setSignaturePaddings(
                  KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,
                  KeyProperties.SIGNATURE_PADDING_RSA_PSS)
              .setCertificateSubject(new X500Principal("CN=CreatorApp local signer"))
              .setCertificateSerialNumber(
                  new BigInteger(128, new SecureRandom()).add(BigInteger.ONE))
              .setCertificateNotAfter(until.getTime())
              .build());
      gen.generateKeyPair();
    }
    return new LocalSigner(
        (PrivateKey) store.getKey(alias, null), (X509Certificate) store.getCertificate(alias));
  }
}
