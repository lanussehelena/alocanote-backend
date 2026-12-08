package com.alocanote.api.service;

import com.alocanote.api.dto.request.RegisterUserRequestDTO;
import com.alocanote.api.dto.request.UpdateUserProfileRequestDTO;
import com.alocanote.api.dto.response.UserResponseDTO;
import com.alocanote.api.exception.BusinessException;
import com.alocanote.api.model.entity.User;
import com.alocanote.api.model.enums.Role;
import com.alocanote.api.repository.ReservationRepository;
import com.alocanote.api.repository.UserRepository;
import com.alocanote.api.util.ProfileImageOptimizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private NotebookService notebookService;

    @InjectMocks
    private UserService userService;

    @Test
    @DisplayName("Deve permitir cadastro com papéis comuns (PROJETISTA, CONFERENTE, CONSULTOR_VENDAS, OUTROS) com ROLE_USER")
    void shouldRegisterWithAllowedRoles() {
        RegisterUserRequestDTO dto = new RegisterUserRequestDTO(
                "João Santos", "joao@alocanote.com", "senha123", "83988887777", Role.CONSULTOR_VENDAS, null
        );

        when(userRepository.existsByEmail("joao@alocanote.com")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("joao@alocanote.com")).thenReturn(false);
        when(userRepository.existsByPhone("83988887777")).thenReturn(false);
        when(passwordEncoder.encode("senha123")).thenReturn("encoded-pass");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(10L);
            return u;
        });

        UserResponseDTO response = userService.register(dto);

        assertNotNull(response);
        assertEquals(Role.CONSULTOR_VENDAS, response.role());
        assertEquals("ROLE_USER", response.accessLevel());
        assertEquals(Boolean.FALSE, response.emailVerified());
    }

    @Test
    @DisplayName("Deve rejeitar tentativa de auto-cadastro como ADMINISTRADOR")
    void shouldRejectRegistrationAsAdmin() {
        RegisterUserRequestDTO dto = new RegisterUserRequestDTO(
                "Hacker", "hacker@alocanote.com", "senha123", "83999998888", Role.ADMINISTRADOR, null
        );

        BusinessException exception = assertThrows(BusinessException.class, () -> userService.register(dto));
        assertTrue(exception.getMessage().contains("Não é permitido cadastrar-se como Administrador"));
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve rejeitar tentativa de usuário comum alterar próprio perfil para ADMINISTRADOR")
    void shouldRejectProfileUpdateToAdmin() {
        User user = User.builder()
                .id(1L)
                .name("Maria Silva")
                .email("maria@alocanote.com")
                .role(Role.PROJETISTA)
                .accessLevel("ROLE_USER")
                .build();

        UpdateUserProfileRequestDTO dto = new UpdateUserProfileRequestDTO(
                "Maria Hacker", null, null, Role.ADMINISTRADOR, null, null, null, null, null, null, null, null, null
        );

        when(userRepository.findByEmail("maria@alocanote.com")).thenReturn(Optional.of(user));

        BusinessException exception = assertThrows(BusinessException.class, () ->
                userService.updateCurrentUser("maria@alocanote.com", dto)
        );

        assertTrue(exception.getMessage().contains("Não é permitido alterar seu perfil para Administrador"));
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deve permitir alterar próprio perfil para outro papel permitido (ex: CONFERENTE)")
    void shouldAllowProfileUpdateToAllowedRole() {
        User user = User.builder()
                .id(1L)
                .name("Maria Silva")
                .email("maria@alocanote.com")
                .role(Role.PROJETISTA)
                .accessLevel("ROLE_USER")
                .build();

        UpdateUserProfileRequestDTO dto = new UpdateUserProfileRequestDTO(
                "Maria Atualizada", null, null, Role.CONFERENTE, null, null, null, null, null, null, null, null, null
        );

        when(userRepository.findByEmail("maria@alocanote.com")).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponseDTO response = userService.updateCurrentUser("maria@alocanote.com", dto);

        assertNotNull(response);
        assertEquals(Role.CONFERENTE, response.role());
        assertEquals("ROLE_USER", response.accessLevel());
    }

    @Test
    @DisplayName("Deve comprimir automaticamente foto de perfil Base64 grande ao atualizar o próprio perfil")
    void shouldCompressLargeProfilePictureOnUpdateCurrentUser() throws Exception {
        User user = User.builder()
                .id(2L)
                .name("Admin")
                .email("admin@alocanote.com")
                .role(Role.ADMINISTRADOR)
                .accessLevel("ROLE_ADMIN")
                .build();

        BufferedImage img = new BufferedImage(1000, 800, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(7);
        for (int y = 0; y < 800; y++) {
            for (int x = 0; x < 1000; x++) {
                img.setRGB(x, y, random.nextInt(0xFFFFFF));
            }
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        String hugeBase64 = "data:image/png;base64," + Base64.getEncoder().encodeToString(baos.toByteArray());
        assertTrue(hugeBase64.length() > ProfileImageOptimizer.MAX_DATA_URI_LENGTH);

        UpdateUserProfileRequestDTO dto = new UpdateUserProfileRequestDTO(
                null, null, hugeBase64, null, null, null, null, null, null, null, null, null, null
        );

        when(userRepository.findByEmail("admin@alocanote.com")).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponseDTO response = userService.updateCurrentUser("admin@alocanote.com", dto);

        assertNotNull(response.profilePictureUrl());
        assertTrue(response.profilePictureUrl().startsWith("data:image/jpeg;base64,"));
        assertTrue(response.profilePictureUrl().length() <= ProfileImageOptimizer.MAX_DATA_URI_LENGTH);
    }

    @Test
    @DisplayName("Deve rejeitar foto de perfil Base64 gigante e corrompida ao atualizar o próprio perfil")
    void shouldRejectHugeCorruptedProfilePicture() {
        User user = User.builder()
                .id(2L)
                .name("Admin")
                .email("admin@alocanote.com")
                .role(Role.ADMINISTRADOR)
                .accessLevel("ROLE_ADMIN")
                .build();

        String invalidHuge = "data:image/jpeg;base64," + "X".repeat(ProfileImageOptimizer.MAX_DATA_URI_LENGTH + 10_000);
        UpdateUserProfileRequestDTO dto = new UpdateUserProfileRequestDTO(
                null, null, invalidHuge, null, null, null, null, null, null, null, null, null, null
        );

        when(userRepository.findByEmail("admin@alocanote.com")).thenReturn(Optional.of(user));

        assertThrows(BusinessException.class, () -> userService.updateCurrentUser("admin@alocanote.com", dto));
        verify(userRepository, never()).save(any());
    }
}
