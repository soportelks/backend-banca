package com.lksbaas.mx.v2.domain.repository;

import com.lksbaas.mx.v2.domain.entity.AutorizacionOperacionEntity;
import com.lksbaas.mx.v2.domain.entity.BitacoraTrazabilidadEntity;
import com.lksbaas.mx.v2.domain.entity.ChallengeMfaEntity;
import com.lksbaas.mx.v2.domain.entity.SesionUsuarioEntity;
import com.lksbaas.mx.v2.domain.entity.UsuarioMfaTotpEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:v2jpa;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;INIT=RUNSCRIPT FROM 'classpath:h2-init-schemas.sql'",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
class V2RepositoriesH2Test {

    @Autowired
    private UsuarioMfaTotpJpaRepository mfaRepository;
    @Autowired
    private ChallengeMfaJpaRepository challengeRepository;
    @Autowired
    private SesionUsuarioJpaRepository sesionRepository;
    @Autowired
    private AutorizacionOperacionJpaRepository autorizacionRepository;
    @Autowired
    private BitacoraTrazabilidadJpaRepository trazabilidadRepository;

    @Test
    @DisplayName("Persiste entidades MFA/sesiones y ejecuta consumo atómico en JPA/H2")
    void debePersistirYConsumirAtomicamente() {
        UsuarioMfaTotpEntity mfa = new UsuarioMfaTotpEntity();
        mfa.setProspectoId(99);
        mfa.setNumeroCliente("CLI-99");
        mfa.setSecretoCifrado("cipher");
        mfa.setIvGcm("iv");
        mfa.setTotpActivo(true);
        mfaRepository.saveAndFlush(mfa);
        assertTrue(mfaRepository.findByProspectoId(99).isPresent());

        ChallengeMfaEntity ch = new ChallengeMfaEntity();
        ch.setChallengeId("ch-99");
        ch.setProspectoId(99);
        ch.setProposito("ENROLAMIENTO_EMAIL");
        ch.setEstado("PENDIENTE");
        ch.setExpiraEn(LocalDateTime.now().plusMinutes(5));
        challengeRepository.saveAndFlush(ch);
        assertEquals(1, challengeRepository.revocarChallengesPendientes(99, "ENROLAMIENTO_EMAIL"));

        SesionUsuarioEntity sesion = new SesionUsuarioEntity();
        sesion.setSessionId("s-99");
        sesion.setProspectoId(99);
        sesion.setNumeroCliente("CLI-99");
        sesion.setNumeroTelefono("5599999999");
        sesion.setJtiActual("jti-99");
        sesion.setRefreshTokenHash("hash-r-99");
        sesion.setTabIdHash("hash-t-99");
        sesion.setScope("FULL");
        sesion.setEstado("ACTIVA");
        sesion.setExpiraEn(LocalDateTime.now().plusHours(1));
        sesionRepository.saveAndFlush(sesion);
        assertEquals(1, sesionRepository.reemplazarSesionesActivasPorProspecto(99));
        assertEquals(0, sesionRepository.revocarSesionesActivasPorProspecto(99));

        AutorizacionOperacionEntity authOp = new AutorizacionOperacionEntity();
        authOp.setTokenAutorizacion("tok-99");
        authOp.setProspectoId(99);
        authOp.setNumeroCliente("CLI-99");
        authOp.setSessionId("s-99");
        authOp.setTipoOperacion("TRANSFERENCIA_SPEI");
        authOp.setPayloadHash("hash-pay");
        authOp.setUsada(false);
        authOp.setExpiraEn(LocalDateTime.now().plusMinutes(2));
        autorizacionRepository.saveAndFlush(authOp);

        LocalDateTime ahora = LocalDateTime.now();
        // Otro cliente no puede consumir
        assertEquals(0, autorizacionRepository.consumirAtomicamente(
                "tok-99", 100, "CLI-100", "s-99", "TRANSFERENCIA_SPEI", "hash-pay", ahora));
        // Cliente, sesión, tipo y payload exactos consumen exactamente 1 vez
        assertEquals(1, autorizacionRepository.consumirAtomicamente(
                "tok-99", 99, "CLI-99", "s-99", "TRANSFERENCIA_SPEI", "hash-pay", ahora));
        // Reuso bloqueado
        assertEquals(0, autorizacionRepository.consumirAtomicamente(
                "tok-99", 99, "CLI-99", "s-99", "TRANSFERENCIA_SPEI", "hash-pay", ahora));

        BitacoraTrazabilidadEntity traza = new BitacoraTrazabilidadEntity();
        traza.setTraceId("tr-99");
        traza.setNivel("WARN");
        traza.setCategoria("SESION");
        traza.setEvento("SESION_REEMPLAZADA");
        traza.setIdentificadorUsuario("5599999999");
        traza.setCodigoHttp(401);
        traza.setMensaje("Sesión desplazada");
        trazabilidadRepository.saveAndFlush(traza);
        assertEquals(1, trazabilidadRepository.findTop50ByIdentificadorUsuarioOrderByFechaEventoDesc("5599999999").size());
    }
}
