package main

import (
	"flag"
	"fmt"
	"sync"
	"unsafe"
)

// 自定义错误类型，用来演示 typed nil 放进 error 接口后的经典陷阱
type BizError struct {
	Code int
	Msg  string
}

func (e *BizError) Error() string {
	return fmt.Sprintf("[%d] %s", e.Code, e.Msg)
}

func maybeFail(ok bool) *BizError {
	if ok {
		return nil // 返回的是 *BizError 类型的 nil 指针
	}
	return &BizError{Code: 500, Msg: "upstream timeout"}
}

func demoSliceSharingAndGrow() {
	fmt.Println("=== 1. Slice 共享底层数组与 append 扩容脱钩 ===")
	base := make([]int, 3, 4) // len=3, cap=4
	base[0], base[1], base[2] = 10, 20, 30
	sub := base[1:3] // 与 base 共享同一个底层数组，len=2, cap=3

	fmt.Printf("初始: base=%v (len=%d cap=%d ptr=%p) | sub=%v (len=%d cap=%d ptr=%p)\n",
		base, len(base), cap(base), &base[0],
		sub, len(sub), cap(sub), &sub[0])

	// 修改 sub[0] 会直接篡改 base[1]
	sub[0] = 999
	fmt.Printf("改 sub[0]=999 后: base=%v | sub=%v\n", base, sub)

	// sub 还有空余 cap（cap=3, len=2），append 仍在原底层数组末尾写，base 看不到 len 变化但共享内存已变
	sub = append(sub, 40)
	fmt.Printf("sub append(40) 未扩容: base=%v (len=%d cap=%d ptr=%p) | sub=%v (len=%d cap=%d ptr=%p)\n",
		base, len(base), cap(base), &base[0],
		sub, len(sub), cap(sub), &sub[0])

	// base 再 append(777) 会直接覆盖 sub[2]（原本的 40）！
	base = append(base, 777)
	fmt.Printf("base append(777) 踩踏后: base=%v (ptr=%p) | sub=%v (ptr=%p)\n",
		base, &base[0], sub, &sub[0])

	// sub 再 append(888) 超出 cap=3，触发 growslice，分配新数组并彻底脱钩
	sub = append(sub, 888)
	sub[0] = -1
	fmt.Printf("sub append(888) 扩容脱钩并改 sub[0]=-1: base=%v (ptr=%p) | sub=%v (len=%d cap=%d ptr=%p)\n",
		base, &base[0], sub, len(sub), cap(sub), &sub[0])

	// 使用三下标切片表达式 s[low:high:max] 强制限制容量，避免互相踩踏
	safeBase := []int{10, 20, 30, 40}
	safeSub := safeBase[1:3:3] // len=2, cap=2，append 时必然重新分配
	safeSub = append(safeSub, 555)
	fmt.Printf("三下标保护 safeBase[1:3:3] append(555) 后: safeBase=%v | safeSub=%v (len=%d cap=%d)\n",
		safeBase, safeSub, len(safeSub), cap(safeSub))

	fmt.Println("\n--- Go 1.27.5 Slice 实际扩容序列观测 (type: int, 8B) ---")
	var s []int
	lastCap := cap(s)
	var history []string
	for i := 0; i < 2000; i++ {
		s = append(s, i)
		if cap(s) != lastCap {
			ratio := float64(cap(s)) / max(float64(lastCap), 1)
			history = append(history, fmt.Sprintf("%d->%d(%.2fx)", lastCap, cap(s), ratio))
			lastCap = cap(s)
		}
	}
	fmt.Println(history)
}

func demoMapBehavior(crashConcurrent bool) {
	fmt.Println("\n=== 2. Map 遍历随机性与并发写检测 ===")
	m := map[string]int{"alpha": 1, "beta": 2, "gamma": 3, "delta": 4, "epsilon": 5}
	for round := 1; round <= 3; round++ {
		var keys []string
		for k := range m {
			keys = append(keys, k)
		}
		fmt.Printf("遍历第 %d 轮 key 顺序: %v\n", round, keys)
	}

	if crashConcurrent {
		fmt.Println("即将故意触发并发写 map（不可被 recover 捕获的 fatal error）...")
		shared := make(map[int]int)
		var wg sync.WaitGroup
		for g := 0; g < 4; g++ {
			wg.Add(1)
			go func(id int) {
				defer wg.Done()
				for i := 0; i < 10000; i++ {
					shared[i+id*10000] = i
				}
			}(g)
		}
		wg.Wait()
	} else {
		fmt.Println("提示：加上参数 -crash-map 可现场复现 fatal error: concurrent map writes")
	}
}

// 仅用于观测 iface 的两个机器字（tab, data），切勿在业务代码依赖内部 ABI
type fakeIface struct {
	tab  uintptr
	data uintptr
}

func demoInterfaceTypedNil() {
	fmt.Println("\n=== 3. Interface (iface) typed nil 经典陷阱 ===")
	var err error = maybeFail(true)
	raw := *(*fakeIface)(unsafe.Pointer(&err))
	fmt.Printf("typed nil 赋给 error: err==nil ? %v | type=%T | val=%v | tab=0x%x | data=0x%x\n",
		err == nil, err, err, raw.tab, raw.data)

	var trueNil error = nil
	rawNil := *(*fakeIface)(unsafe.Pointer(&trueNil))
	fmt.Printf("真正的 nil error:     err==nil ? %v | type=%T | val=%v | tab=0x%x | data=0x%x\n",
		trueNil == nil, trueNil, trueNil, rawNil.tab, rawNil.data)

	// 正确做法：函数返回值类型为 error 接口时，直接 return nil
	safeMaybeFail := func(ok bool) error {
		if ok {
			return nil
		}
		return &BizError{Code: 500, Msg: "upstream timeout"}
	}
	fixed := safeMaybeFail(true)
	fmt.Printf("修复后返回 nil error: fixed==nil ? %v\n", fixed == nil)
}

func main() {
	crashMap := flag.Bool("crash-map", false, "trigger fatal concurrent map writes")
	flag.Parse()

	demoSliceSharingAndGrow()
	demoMapBehavior(*crashMap)
	demoInterfaceTypedNil()
}
