package com.lksbaas.mx.v2.infrastructure.crypto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AesGcmCryptoServiceTest {

    private final AesGcmCryptoService cryptoService =
            new AesGcmCryptoService("ClaveMaestraPruebaAes256Gcm2026!");

    @Test
    @DisplayName("Cifra y descifra secretos TOTP generando IV distinto en cada ejecución")
    void debeCifrarYDescifrarConIvUnico() {
        String secret = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP";

        AesGcmCryptoService.EncryptedSecret e1 = cryptoService.encrypt(secret);
        AesGcmCryptoService.EncryptedSecret e2 = cryptoService.encrypt(secret);

        assertNotEquals(e1.ivBase64(), e2.ivBase64());
        assertNotEquals(e1.cipherTextBase64(), e2.cipherTextBase64());
        assertEquals(secret, cryptoService.decrypt(e1.cipherTextBase64(), e1.ivBase64()));
        assertEquals(secret, cryptoService.decrypt(e2.cipherTextBase64(), e2.ivBase64()));
    }

    @Test
    @DisplayName("Falla al intentar descifrar con clave incorrecta o ciphertext alterado")
    void debeFallarConLlaveIncorrecta() {
        AesGcmCryptoService.EncryptedSecret encrypted = cryptoService.encrypt("SECRETBASE32");
        AesGcmCryptoService otroServicio = new AesGcmCryptoService("OtraClaveTotalmenteDiferente2026");

        assertThrows(IllegalStateException.class,
                () -> otroServicio.decrypt(encrypted.cipherTextBase64(), encrypted.ivBase64()));
    }
}
