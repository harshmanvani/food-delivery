package org.example.fooddeliverybackend.repository;

import org.example.fooddeliverybackend.entity.Customer;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerRepository extends JpaRepository<Customer, Long> {
}
