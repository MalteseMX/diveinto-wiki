"""实验 04：可变默认参数事故与浅拷贝 vs 深拷贝陷阱"""

import copy
import sys


def buggy_add_tag(tag: str, tags: list[str] = []) -> list[str]:
    tags.append(tag)
    return tags


def safe_add_tag(tag: str, tags: list[str] | None = None) -> list[str]:
    if tags is None:
        tags = []
    tags.append(tag)
    return tags


def demo_mutable_default() -> None:
    print("=== 1. 可变默认参数坑 (默认值在 def 定义时仅创建一次) ===")
    print(f"  初始 __defaults__: {buggy_add_tag.__defaults__} (id={id(buggy_add_tag.__defaults__[0])})")
    r1 = buggy_add_tag("python")
    r2 = buggy_add_tag("fastapi")
    print(f"  第 1 次返回 r1 = {r1}")
    print(f"  第 2 次返回 r2 = {r2}")
    print(f"  r1 is r2 -> {r1 is r2}, 最终 __defaults__ = {buggy_add_tag.__defaults__}")

    print("\n=== 2. 正确写法：使用 None 作为哨兵值 ===")
    s1 = safe_add_tag("python")
    s2 = safe_add_tag("fastapi")
    print(f"  第 1 次返回 s1 = {s1}")
    print(f"  第 2 次返回 s2 = {s2}")
    print(f"  s1 is s2 -> {s1 is s2}")


def demo_shallow_vs_deep_copy() -> None:
    print("\n=== 3. 浅拷贝 vs 深拷贝：嵌套容器里的共享炸弹 ===")
    origin = {"user": "alice", "roles": ["reader", "editor"]}
    shallow = copy.copy(origin)
    deep = copy.deepcopy(origin)

    shallow["user"] = "bob"
    shallow["roles"].append("admin")

    print(f"  修改 shallow['user']='bob' 并向 shallow['roles'] 追加 'admin' 后：")
    print(f"    origin  = {origin}")
    print(f"    shallow = {shallow}")
    print(f"    deep    = {deep}")
    print(f"  外层字典是否同一对象: origin is shallow -> {origin is shallow}")
    print(f"  内层 roles 是否同一对象: origin['roles'] is shallow['roles'] -> {origin['roles'] is shallow['roles']}")
    print(f"  内层 roles 是否同一对象: origin['roles'] is deep['roles']    -> {origin['roles'] is deep['roles']}")


if __name__ == "__main__":
    print(f"Python {sys.version}")
    demo_mutable_default()
    demo_shallow_vs_deep_copy()
