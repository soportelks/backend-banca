package com.lksbaas.mx.v2.infrastructure.security;

import com.lksbaas.mx.util.AESUtil;
import com.lksbaas.mx.v2.domain.entity.ProspectoEntity;
import com.lksbaas.mx.v2.domain.repository.ProspectoJpaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PasswordSecurityServiceTest {

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(10);

    @Mock
    private AESUtil aesUtil;

    @Mock
    private ProspectoJpaRepository prospectoRepository;

    private PasswordSecurityService service;

    @BeforeEach
    void setUp() {
        service = new PasswordSecurityService(passwordEncoder, aesUtil, "TempReset#2026");
    }

    @Test
    @DisplayName("Migra transparentemente contraseña AES heredada hacia BCrypt y detecta contraseña temporal")
    void debeMigrarAesABcryptYDetectarResetTemporal() throws Exception {
        ProspectoEntity prospecto = new ProspectoEntity();
        prospecto.setProspectoId(10);
        prospecto.setContrasenaLegacy("CIFRADO_AES");

        when(aesUtil.descifrar("CIFRADO_AES")).thenReturn("TempReset#2026");

        PasswordSecurityService.PasswordCheckResult result =
                service.verifyPassword(prospecto, "TempReset#2026");

        assertTrue(result.valid());
        assertTrue(result.needsBcryptMigration());
        assertTrue(result.requiresPasswordChange());

        service.upgradePasswordIfNeeded(prospecto, "TempReset#2026", result, prospectoRepository);

        assertNotNull(prospecto.getContrasenaHash());
        assertTrue(passwordEncoder.matches("TempReset#2026", prospecto.getContrasenaHash()));
        assertEquals(PasswordSecurityService.ALGO_BCRYPT, prospecto.getContrasenaAlgoritmo());
        assertTrue(Boolean.TRUE.equals(prospecto.getRequiereCambioContrasena()));
        verify(prospectoRepository).save(prospecto);
    }

    @Test
    @DisplayName("Valida política de nueva contraseña y prohíbe reutilizar la temporal por defecto")
    void debeValidarPoliticaYProhibirTemporal() {
        assertThrows(IllegalArgumentException.class, () -> service.validateAndEncodeNewPassword("corta"));
        assertThrows(IllegalArgumentException.class, () -> service.validateAndEncodeNewPassword("SinSimbolo2026"));
        assertThrows(IllegalArgumentException.class, () -> service.validateAndEncodeNewPassword("Con Espacio#2026"));
        assertThrows(IllegalArgumentException.class, () -> service.validateAndEncodeNewPassword("A".repeat(62) + "a1#"));
        assertThrows(IllegalArgumentException.class, () -> service.validateAndEncodeNewPassword("TempReset#2026"));

        String hash = service.validateAndEncodeNewPassword("MiClaveSegura#2026");
        assertTrue(passwordEncoder.matches("MiClaveSegura#2026", hash));
    }

    @Test
    @DisplayName("Permite acceder con default-reset-value cuando requiereCambioContrasena=true y AES heredado no descifra")
    void debePermitirAccesoConContrasenaTemporalSinHashBcrypt() throws Exception {
        ProspectoEntity prospecto = new ProspectoEntity();
        prospecto.setProspectoId(25);
        prospecto.setContrasenaLegacy("CIFRADO_LLAVE_ANTERIOR");
        prospecto.setContrasenaHash(null);
        prospecto.setRequiereCambioContrasena(true);

        when(aesUtil.descifrar("CIFRADO_LLAVE_ANTERIOR")).thenThrow(new IllegalStateException("Bad padding"));

        PasswordSecurityService.PasswordCheckResult ok =
                service.verifyPassword(prospecto, "TempReset#2026");
        assertTrue(ok.valid());
        assertTrue(ok.needsBcryptMigration());
        assertTrue(ok.requiresPasswordChange());

        PasswordSecurityService.PasswordCheckResult fail =
                service.verifyPassword(prospecto, "OtraContrasena");
        assertFalse(fail.valid());
    }
}
