package main

import (
	"fmt"
	"runtime"
	"time"
)

type User struct {
	ID   int64
	Name string
}

// 1. 局部变量不逃逸：生命周期完全局限于栈帧内部
//go:noinline
func noEscapeLocal() int64 {
	u := User{ID: 1, Name: "alice"}
	return u.ID
}

// 2. 返回局部变量指针：必然逃逸到堆上
//go:noinline
func escapeReturnPtr() *User {
	u := User{ID: 2, Name: "bob"}
	return &u
}

// 3. 闭包捕获外部变量并继续存活：count 逃逸到堆
//go:noinline
func escapeClosure() func() int {
	count := 0
	return func() int {
		count++
		return count
	}
}

// 4. 装入 any / interface{} 并传给 fmt.Println：可能引发装箱逃逸
//go:noinline
func escapeInterface() {
	x := 42
	fmt.Println("interface boxed value:", x)
}

// 5. 大对象（> 64KB）直接分配到堆上，防止撑爆协程初始 2KB 栈
//go:noinline
func escapeLargeSlice() int {
	buf := make([]byte, 128*1024) // 128KB
	buf[0] = 1
	return int(buf[0])
}

// 6. 编译期未知长度的 slice：逃逸到堆上
//go:noinline
func escapeDynamicSlice(n int) int {
	buf := make([]byte, n)
	buf[0] = 2
	return int(buf[0])
}

func runGCWorkload() {
	// 保留一部分“老年代”存活对象，观察 heap0 -> heap1 -> heap2 和 goal 的变化
	retained := make([][]byte, 0, 64)
	for round := 0; round < 200; round++ {
		// 高频分配短命小对象/切片制造 GC 压力
		tmp := make([]byte, 256*1024)
		tmp[0] = byte(round)
		if round%8 == 0 && len(retained) < 64 {
			retained = append(retained, make([]byte, 512*1024))
		}
		if round%25 == 0 {
			time.Sleep(5 * time.Millisecond)
		}
	}
	var ms runtime.MemStats
	runtime.ReadMemStats(&ms)
	fmt.Printf("GC workload complete: NumGC=%d, HeapAlloc=%d MB, RetainedBlocks=%d\n",
		ms.NumGC, ms.HeapAlloc>>20, len(retained))
}

func main() {
	_ = noEscapeLocal()
	u := escapeReturnPtr()
	next := escapeClosure()
	fmt.Printf("user=%s, count=%d\n", u.Name, next())
	escapeInterface()
	_ = escapeLargeSlice()
	_ = escapeDynamicSlice(16)
	runGCWorkload()
}
