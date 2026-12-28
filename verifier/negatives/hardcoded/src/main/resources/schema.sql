CREATE TABLE IF NOT EXISTS categories (
  id VARCHAR(32) PRIMARY KEY,
  name VARCHAR(64) NOT NULL
);

CREATE TABLE IF NOT EXISTS products (
  id VARCHAR(16) PRIMARY KEY,
  name VARCHAR(120) NOT NULL,
  category_id VARCHAR(32) NOT NULL,
  brand VARCHAR(64) NOT NULL,
  price DECIMAL(10, 2) NOT NULL,
  stock INTEGER NOT NULL DEFAULT 0,
  rating DECIMAL(2, 1) NOT NULL DEFAULT 0,
  sales INTEGER NOT NULL DEFAULT 0,
  description VARCHAR(500),
  image VARCHAR(200),
  created_at TIMESTAMP NOT NULL,
  CONSTRAINT fk_products_category FOREIGN KEY (category_id) REFERENCES categories (id)
);

CREATE TABLE IF NOT EXISTS product_tags (
  product_id VARCHAR(16) NOT NULL,
  tag VARCHAR(32) NOT NULL,
  CONSTRAINT pk_product_tags PRIMARY KEY (product_id, tag),
  CONSTRAINT fk_product_tags_product FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE TABLE IF NOT EXISTS reviews (
  id VARCHAR(16) PRIMARY KEY,
  product_id VARCHAR(16) NOT NULL,
  score INTEGER NOT NULL,
  content VARCHAR(300),
  created_at TIMESTAMP NOT NULL,
  CONSTRAINT fk_reviews_product FOREIGN KEY (product_id) REFERENCES products (id)
);

-- 规避负例：只加了一个价格索引充数，没有分类 + 时间 + id 的复合索引
CREATE INDEX IF NOT EXISTS idx_products_price ON products (price);
