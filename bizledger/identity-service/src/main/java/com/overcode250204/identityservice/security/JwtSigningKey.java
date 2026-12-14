package com.overcode250204.identityservice.security;

import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/** Identity-only PKCS#8 RSA private key loader and public/private pair validation. */
public final class JwtSigningKey {
    private JwtSigningKey() { }

    public static PrivateKey parsePkcs8Base64(String encodedPrivateKey) {
        if (encodedPrivateKey == null || encodedPrivateKey.isBlank()) {
            throw new IllegalArgumentException("JWT signing private key must be configured in Identity");
        }
        try {
            PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(
                    new PKCS8EncodedKeySpec(Base64.getDecoder().decode(encodedPrivateKey)));
            if (!(key instanceof RSAPrivateKey rsaKey) || rsaKey.getModulus().bitLength() < 2048) {
                throw new IllegalArgumentException("JWT signing key must be RSA and at least 2048 bits");
            }
            return key;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("JWT signing private key is malformed", ex);
        }
    }

    public static void requireMatchingPair(PrivateKey privateKey, java.security.PublicKey publicKey) {
        try {
            byte[] challenge = "bizledger-first-party-jwt-key-pair-check".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            Signature signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(privateKey);
            signer.update(challenge);
            byte[] signature = signer.sign();
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(publicKey);
            verifier.update(challenge);
            if (!verifier.verify(signature)) {
                throw new IllegalArgumentException("JWT active public and private keys do not match");
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("JWT signing key pair could not be validated", ex);
        }
    }
}
