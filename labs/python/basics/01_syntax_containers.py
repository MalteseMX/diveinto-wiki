"""实跑方式（在仓库根目录执行）：
    uv run --no-project --python 3.15 python labs/python/basics/01_syntax_containers.py

对应文章：docs/02-backend/python/00a-basics-syntax-and-containers.md
"""

import sys
import time

print(f"Python {sys.version.split()[0]}")

print("\n=== 1. 变量是便利贴（引用绑定）与 is vs == ===")
a = [1, 2]
b = a  # 把便利贴 b 也贴到同一个 list 对象上
b.append(3)
print(f"a={a}, b={b}, a is b -> {a is b}, id(a)==id(b) -> {id(a) == id(b)}")
b = [9, 9]  # 重新把 b 贴到新对象，不影响 a
print(f"重新绑定 b 后: a={a}, b={b}, a is b -> {a is b}")

x = [1, 2, 3]
y = [1, 2, 3]
print(f"内容相等但对象不同: x == y -> {x == y}, x is y -> {x is y}")

print("\n=== 2. 动态强类型：不会偷偷做字符串 + 数字拼接 ===")
try:
    _ = "1" + 1
except TypeError as exc:
    print(f'"1" + 1 报错: {type(exc).__name__}: {exc}')

print("\n=== 3. str (Unicode) vs bytes (UTF-8) ===")
text = "Hi你好🚀"
raw = text.encode("utf-8")
print(f"text = {text!r}, len(str) = {len(text)} 字符")
print(f"raw  = {raw!r}, len(bytes) = {len(raw)} 字节")
print(f"raw.hex(' ') = {raw.hex(' ')}")
print(f"raw.decode('utf-8') = {raw.decode('utf-8')!r}")
try:
    b"\xe4\xbd".decode("utf-8")  # 截断的半个汉字字节
except UnicodeDecodeError as exc:
    print(f"半个汉字解码报错: {exc}")

print("\n=== 4. 四大容器特性与 tuple 装可变对象悖论 ===")
t = (1, [10, 20])
print(f"初始 tuple: {t}")
t[1].append(30)  # tuple 存的引用地址没变，inner list 原地被改了！
print(f"t[1].append(30) 后: {t}")
try:
    t[1] += [40]  # 经典悖论：先原地 extend 再尝试回写 tuple 槽位，抛异常但 list 已改！
except TypeError as exc:
    print(f"t[1] += [40] 报错 {type(exc).__name__}: {exc}，但 tuple 竟然变成: {t}")

d = {"c": 3, "a": 1, "b": 2}
print(f"dict 保持插入顺序 (3.7+): {list(d.items())}")
s = {3, 1, 2, 1, 3}
print(f"set 自动去重: {s}")

print("\n=== 5. 两大经典容器惨案 ===")
bad_grid = [[]] * 3
bad_grid[0].append("X")
print(f"[[]] * 3 惨案: {bad_grid}  (id 相同: {id(bad_grid[0]) == id(bad_grid[1])})")

good_grid = [[] for _ in range(3)]
good_grid[0].append("X")
print(f"列表推导式正例: {good_grid}  (id 相同: {id(good_grid[0]) == id(good_grid[1])})")

nums = [1, 2, 3, 4, 5, 6]
for n in nums:
    if n % 2 == 0:
        nums.remove(n)
# 改成连续偶数更能直观暴露漏删
evens = [2, 4, 6, 8]
for n in evens:
    if n % 2 == 0:
        evens.remove(n)
print(f"边遍历边 remove 漏删连续偶数 [2,4,6,8] -> {evens}")
print(f"推导式安全过滤 [2,4,6,8] -> {[n for n in [2, 4, 6, 8] if n % 2 != 0]}")

print("\n=== 6. 切片浅拷贝、解包与海象运算符 ===")
orig = [[1], [2], [3]]
copied = orig[:]  # 浅拷贝
reversed_view = orig[::-1]
orig[0].append(99)
print(f"切片浅拷贝后改内层: orig={orig}, copied={copied}, reversed={reversed_view}")

head, *mid, tail = [10, 20, 30, 40, 50]
print(f"解包: head={head}, mid={mid}, tail={tail}")
merged = {"a": 1, "b": 2} | {"b": 20, "c": 3}
print(f"dict 合并 |: {merged}")
if (n_len := len(merged)) > 2:
    print(f"海象运算符 := 捕获长度: {n_len}")

print("\n=== 7. Falsy 真假值陷阱 ===")
falsy_items = [0, 0.0, "", [], {}, set(), None, False]
print("全为 Falsy:", all(not item for item in falsy_items))
discount = 0
print(f"误写 if discount:      -> {'有折扣' if discount else '未配置(误判!)'}")
print(f"正写 if discount is not None: -> {'有折扣(0元)' if discount is not None else '未配置'}")

print("\n=== 8. 成员查询耗时对比: list O(N) vs set O(1) ===")
size = 10_000
data_list = list(range(size))
data_set = set(data_list)
targets = [size - 1, -1] * 1_000  # 2000 次 worst-case 查询

t0 = time.perf_counter()
_ = sum(1 for q in targets if q in data_list)
t_list = (time.perf_counter() - t0) * 1000

t0 = time.perf_counter()
_ = sum(1 for q in targets if q in data_set)
t_set = (time.perf_counter() - t0) * 1000

print(f"2000 次查询 (N={size}): list={t_list:.2f} ms | set={t_set:.3f} ms | 约快 {t_list / max(t_set, 1e-6):.0f}x")
