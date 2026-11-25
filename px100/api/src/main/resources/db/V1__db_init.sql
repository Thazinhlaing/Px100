-- Product information
CREATE TABLE product (
    id VARCHAR(100) PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    colorway VARCHAR(100) NOT NULL,
    image_url TEXT,
    size_system VARCHAR(20) NOT NULL
);

-- Stock for each product and size
-- 
CREATE TABLE inventory (
    product_id VARCHAR(100) NOT NULL,
    size_code VARCHAR(20) NOT NULL,
    initial_quantity INTEGER NOT NULL,
    remaining INTEGER NOT NULL,

    PRIMARY KEY (product_id, size_code),

    CONSTRAINT inventory_product_fk
        FOREIGN KEY (product_id)
        REFERENCES product(id),

    CONSTRAINT inventory_initial_nonnegative
        CHECK (initial_quantity >= 0),

    CONSTRAINT inventory_remaining_valid
        CHECK (
            remaining >= 0
            AND remaining <= initial_quantity
        )
);

-- Purchase attempts and their recorded outcomes
-- TIMESSTAMPTZ : timestamp with time-zone handling
CREATE TABLE purchase_attempt (
    idempotency_key UUID PRIMARY KEY,
    product_id VARCHAR(100) NOT NULL,
    size_code VARCHAR(20) NOT NULL,
    quantity INTEGER NOT NULL DEFAULT 1,
    status VARCHAR(20) NOT NULL,
    purchase_id UUID UNIQUE,
    http_status INTEGER,
    response_body JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,

    CONSTRAINT attempt_inventory_fk
        FOREIGN KEY (product_id, size_code)
        REFERENCES inventory(product_id, size_code),

    CONSTRAINT attempt_quantity_one
        CHECK (quantity = 1),

    CONSTRAINT attempt_status_valid
        CHECK (
            status IN (
                'IN_PROGRESS',
                'SUCCESS',
                'SIZE_SOLD_OUT'
            )
        ),

    CONSTRAINT attempt_outcome_valid
        CHECK (
            (
                status = 'IN_PROGRESS'
                AND purchase_id IS NULL
                AND http_status IS NULL
                AND response_body IS NULL
                AND completed_at IS NULL
            )
            OR
            (
                status = 'SUCCESS'
                AND purchase_id IS NOT NULL
                AND http_status IS NOT NULL
                AND http_status = 201
                AND response_body IS NOT NULL
                AND completed_at IS NOT NULL
            )
            OR
            (
                status = 'SIZE_SOLD_OUT'
                AND purchase_id IS NULL
                AND http_status IS NOT NULL
                AND http_status = 409
                AND response_body IS NOT NULL
                AND completed_at IS NOT NULL
            )
        ),

    CONSTRAINT attempt_response_object
        CHECK (
            response_body IS NULL
            OR jsonb_typeof(response_body) = 'object'
        )
);

CREATE INDEX purchase_attempt_inventory_idx
    ON purchase_attempt (product_id, size_code);

-- One limited-edition sneaker
INSERT INTO product (
    id,
    name,
    description,
    colorway,
    image_url,
    size_system
)
VALUES (
    'px100-sneaker',
    'Px100 Limited Edition',
    'Limited-edition sneaker drop. Simulated purchases only.',
    'Phantom Pink',
    '/images/px100-sneaker.webp',
    'UK'
);

-- Total initial stock: 100 pairs
INSERT INTO inventory (
    product_id,
    size_code,
    initial_quantity,
    remaining
)
VALUES
    ('px100-sneaker', '5',    5,  5),
    ('px100-sneaker', '5.5',  5,  5),
    ('px100-sneaker', '6',   10, 10),
    ('px100-sneaker', '6.5', 10, 10),
    ('px100-sneaker', '7',   15, 15),
    ('px100-sneaker', '7.5', 15, 15),
    ('px100-sneaker', '8',   15, 15),
    ('px100-sneaker', '8.5', 10, 10),
    ('px100-sneaker', '9',   10, 10),
    ('px100-sneaker', '10',   5,  5);

-- Verify the seed contains exactly 100 pairs
DO $$
BEGIN
    IF (
        SELECT SUM(initial_quantity)
        FROM inventory
        WHERE product_id = 'px100-sneaker'
    ) IS DISTINCT FROM 100::BIGINT
    OR (
        SELECT SUM(remaining)
        FROM inventory
        WHERE product_id = 'px100-sneaker'
    ) IS DISTINCT FROM 100::BIGINT THEN
        RAISE EXCEPTION
            'Initial inventory must total exactly 100 pairs';
    END IF;
END;
$$;