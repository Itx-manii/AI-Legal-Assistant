package com.legalassistant.backend;

import com.legalassistant.backend.entity.User;
import com.legalassistant.backend.repository.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.util.List;

@SpringBootApplication
public class BackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(BackendApplication.class, args);
	}

	@Bean
	public CommandLineRunner upgradeExistingUsersToAdmin(UserRepository userRepository) {
		return args -> {
			List<User> users = userRepository.findAll();
			for (User user : users) {
				if ("naumantariq805@gmail.com".equalsIgnoreCase(user.getEmail())) {
					if (!"ROLE_ADMIN".equals(user.getRole())) {
						user.setRole("ROLE_ADMIN");
						userRepository.save(user);
						System.out.println("Restored ADMIN to: " + user.getEmail());
					}
				} else {
					if (!"ROLE_USER".equals(user.getRole())) {
						user.setRole("ROLE_USER");
						userRepository.save(user);
						System.out.println("Demoted back to USER: " + user.getEmail());
					}
				}
			}
		};
	}
}
