"""实验 01：CPython PyObject 体积、容器扩容曲线、小整数池与字符串驻留"""

import sys


def show_sizes() -> None:
    print("=== 1. 基础对象与容器内存占用 (sys.getsizeof) ===")
    samples = [
        ("int 0", 0),
        ("int 1", 1),
        ("int 2**30", 2**30),
        ("int 2**60", 2**60),
        ("int 2**100", 2**100),
        ("float 3.14", 3.14),
        ("bool True", True),
        ("None", None),
        ('str ""', ""),
        ('str "a"', "a"),
        ('str "hello"', "hello"),
        ('str "你"', "你"),
        ("list []", []),
        ("tuple ()", ()),
        ("dict {}", {}),
        ("set()", set()),
    ]
    for label, obj in samples:
        print(f"  {label:<14} -> {sys.getsizeof(obj):>3} bytes  (type={type(obj).__name__})")


def show_list_growth() -> None:
    print("\n=== 2. list 动态数组过度分配扩容曲线 ===")
    arr: list[int] = []
    last_size = sys.getsizeof(arr)
    print(f"  len={len(arr):>2}, size={last_size:>3} bytes")
    for i in range(1, 35):
        arr.append(i)
        cur_size = sys.getsizeof(arr)
        if cur_size != last_size:
            slots = (cur_size - sys.getsizeof([])) // 8
            print(f"  len={len(arr):>2}, size={cur_size:>3} bytes (扩容! 预留约 {slots} 个指针槽)")
            last_size = cur_size


def show_small_int_and_interning() -> None:
    print("\n=== 3. 小整数池边界与运行期对象身份 (3.14: -5~256, 3.15: -5~1024) ===")
    for n in (-6, -5, 0, 256, 257, 1024, 1025):
        # 用运行期计算绕开编译器常量折叠，还原真实的整数缓存边界
        a = int(str(n))
        b = int(str(n))
        print(f"  n={n:>4}: a == b -> {str(a == b):<5}, a is b -> {a is b}")

    print("\n=== 4. 字符串驻留 (Interning) ===")
    s1 = "hello_world"
    s2 = "hello_world"
    s3 = "".join(["hello", "_", "world"])
    s4 = sys.intern(s3)
    s5 = sys.intern("".join(["hello", "_", "world"]))
    print(f"  字面量相同:         s1 is s2 -> {s1 is s2}")
    print(f"  动态拼接未 intern:  s1 is s3 -> {s1 is s3}")
    print(f"  手动 sys.intern 后: s1 is s4 -> {s1 is s4}, s4 is s5 -> {s4 is s5}")


if __name__ == "__main__":
    print(f"Python {sys.version}")
    show_sizes()
    show_list_growth()
    show_small_int_and_interning()
