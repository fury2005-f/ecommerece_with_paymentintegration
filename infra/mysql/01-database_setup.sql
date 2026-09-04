-- Creating database
CREATE DATABASE IF NOT EXISTS bank;
USE bank;

-- Creating customer table
CREATE TABLE IF NOT EXISTS customer (
  id INT PRIMARY KEY AUTO_INCREMENT,
  customer_id VARCHAR(25) UNIQUE,
  customer_name VARCHAR(50),
  branch VARCHAR(13),
  city VARCHAR(25),
  phone VARCHAR(20)
);

-- Create account table
CREATE TABLE IF NOT EXISTS account (
  id INT PRIMARY KEY AUTO_INCREMENT,
  account_id VARCHAR(25) UNIQUE,
  customer_id VARCHAR(25),
  balance DECIMAL(15, 2) DEFAULT 0.00,
  account_type VARCHAR(20),
  FOREIGN KEY (customer_id) REFERENCES customer(customer_id) ON DELETE CASCADE
);

-- Create admin table
CREATE TABLE IF NOT EXISTS admin (
  cust_id VARCHAR(25) PRIMARY KEY,
  password VARCHAR(25)
);

-- Inserting values in admin table
INSERT INTO admin (cust_id, password) VALUES
("admin1", "123456"),
("admin2", "123456")
ON DUPLICATE KEY UPDATE password = VALUES(password);

-- Create user table for login (referenced in login.java)
CREATE TABLE IF NOT EXISTS user (
  username VARCHAR(50) PRIMARY KEY,
  password VARCHAR(50)
);

-- Insert default user for testing
INSERT INTO user (username, password) VALUES
("admin", "123456")
ON DUPLICATE KEY UPDATE password = VALUES(password);

