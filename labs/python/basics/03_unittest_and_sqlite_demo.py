"""实跑方式（在仓库根目录执行，纯标准库零依赖）：
    uv run --no-project --python 3.15 python labs/python/basics/03_unittest_and_sqlite_demo.py

对应文章：docs/02-backend/python/00c-uv-pytest-and-sqlalchemy.md
说明：用标准库 sqlite3 + unittest 演示事务回滚、参数化防 SQL 注入、N+1 vs JOIN/IN 查询次数对比与测试核心模式。
"""

import io
import sqlite3
import sys
import unittest
from unittest.mock import patch

print(f"Python {sys.version.split()[0]}")


def create_seeded_db() -> sqlite3.Connection:
    conn = sqlite3.connect(":memory:")
    conn.execute("CREATE TABLE users (id INTEGER PRIMARY KEY, name TEXT, balance INTEGER)")
    conn.execute("CREATE TABLE orders (id INTEGER PRIMARY KEY, user_id INTEGER, amount INTEGER)")
    users = [(i, f"user_{i}", 1000) for i in range(1, 6)]
    orders = [
        (101, 1, 50), (102, 1, 80),
        (103, 2, 120),
        (104, 3, 30), (105, 3, 60), (106, 3, 90),
        (107, 4, 200),
        (108, 5, 15),
    ]
    conn.executemany("INSERT INTO users VALUES (?, ?, ?)", users)
    conn.executemany("INSERT INTO orders VALUES (?, ?, ?)", orders)
    conn.commit()
    return conn


print("\n=== 1. 参数化查询防 SQL 注入 ===")
conn = create_seeded_db()
evil_input = "user_1' OR '1'='1"
unsafe_sql = f"SELECT name FROM users WHERE name = '{evil_input}'"
print("拼接 SQL 结果 (全部用户被拖库!):", [r[0] for r in conn.execute(unsafe_sql).fetchall()])
safe_rows = conn.execute("SELECT name FROM users WHERE name = ?", (evil_input,)).fetchall()
print("参数化 ? 结果 (安全返回空!):", safe_rows)

print("\n=== 2. 事务原子性：中途异常 ROLLBACK ===")
try:
    conn.execute("BEGIN")
    conn.execute("UPDATE users SET balance = balance - 300 WHERE id = 1")
    raise RuntimeError("模拟扣款后写入账单失败")
except RuntimeError as exc:
    conn.rollback()
    print(f"捕获异常 {exc} -> 执行 ROLLBACK")
print("回滚后 user_1 余额:", conn.execute("SELECT balance FROM users WHERE id = 1").fetchone()[0])

print("\n=== 3. N+1 查询惨案 vs JOIN / selectinload(IN) 统计 ===")


def run_with_trace(db: sqlite3.Connection, label: str, fn):
    sqls: list[str] = []
    db.set_trace_callback(sqls.append)
    result = fn(db)
    db.set_trace_callback(None)
    print(f"\n[{label}] 总 SQL 次数 = {len(sqls)} | 结果示例 = {result[:2]}")
    for i, s in enumerate(sqls, 1):
        print(f"  SQL#{i}: {s}")


def query_n_plus_one(db: sqlite3.Connection):
    users = db.execute("SELECT id, name FROM users").fetchall()
    out = []
    for uid, name in users:
        orders = db.execute("SELECT amount FROM orders WHERE user_id = ?", (uid,)).fetchall()
        out.append((name, [o[0] for o in orders]))
    return out


def query_selectin_style(db: sqlite3.Connection):
    users = db.execute("SELECT id, name FROM users").fetchall()
    uids = [u[0] for u in users]
    placeholders = ",".join("?" for _ in uids)
    rows = db.execute(
        f"SELECT user_id, amount FROM orders WHERE user_id IN ({placeholders})", uids
    ).fetchall()
    grouped: dict[int, list[int]] = {uid: [] for uid in uids}
    for uid, amt in rows:
        grouped[uid].append(amt)
    return [(name, grouped[uid]) for uid, name in users]


def query_join_style(db: sqlite3.Connection):
    rows = db.execute(
        "SELECT u.id, u.name, o.amount FROM users u LEFT JOIN orders o ON u.id = o.user_id ORDER BY u.id"
    ).fetchall()
    grouped: dict[tuple[int, str], list[int]] = {}
    for uid, name, amt in rows:
        grouped.setdefault((uid, name), [])
        if amt is not None:
            grouped[(uid, name)].append(amt)
    return [(name, amts) for (_, name), amts in grouped.items()]


run_with_trace(conn, "反例: 经典 N+1", query_n_plus_one)
run_with_trace(conn, "正例: 模拟 selectinload (IN 批量)", query_selectin_style)
run_with_trace(conn, "正例: 模拟 joinedload (LEFT JOIN)", query_join_style)

print("\n=== 4. 自动化测试核心模式（标准库 unittest 演示） ===")


def fetch_exchange_rate(pair: str) -> float:
    raise ConnectionError("真实测试绝不应依赖外网汇率接口")


def convert_to_cny(amount: float, pair: str) -> float:
    rate = fetch_exchange_rate(pair)
    return round(amount * rate, 2)


class TestOrderService(unittest.TestCase):
    def setUp(self):
        self.db = create_seeded_db()

    def tearDown(self):
        self.db.close()

    def test_parametrized_queries(self):
        for uid, expected in [(1, "user_1"), (5, "user_5")]:
            with self.subTest(uid=uid):
                row = self.db.execute("SELECT name FROM users WHERE id = ?", (uid,)).fetchone()
                self.assertEqual(row[0], expected)

    def test_mock_external_rate(self):
        with patch(__name__ + ".fetch_exchange_rate", return_value=7.2) as mock_fn:
            self.assertEqual(convert_to_cny(100, "USD/CNY"), 720.0)
            mock_fn.assert_called_once_with("USD/CNY")


stream = io.StringIO()
suite = unittest.defaultTestLoader.loadTestsFromTestCase(TestOrderService)
res = unittest.TextTestRunner(stream=stream, verbosity=2).run(suite)
print(stream.getvalue().strip())
print(f"测试通过: {res.wasSuccessful()} | 用例数: {res.testsRun}")
