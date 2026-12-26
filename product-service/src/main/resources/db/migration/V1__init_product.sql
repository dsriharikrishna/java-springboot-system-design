CREATE TABLE products (
    id BIGINT PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    description TEXT NOT NULL,
    price_inr NUMERIC(12, 2) NOT NULL CHECK (price_inr > 0),
    version BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE price_history (
    id UUID PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES products(id),
    old_price_inr NUMERIC(12, 2) NOT NULL,
    new_price_inr NUMERIC(12, 2) NOT NULL,
    changed_by VARCHAR(100) NOT NULL,
    changed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

INSERT INTO products (id, name, description, price_inr, version)
VALUES (
    1,
    'Wireless Headphones Pro',
    'Studio-grade active noise-cancelling wireless headphones with 40-hour battery life.',
    1999.00,
    0
);
