//go:build ignore

// 实跑方式（在 labs/go 目录下执行）：
//   go run basics/errors_defer_demo.go
//
// 对应文章：docs/02-backend/go/00b-errors-defer-and-panic-recover.md
package main

import (
	"errors"
	"fmt"
	"os"
	"os/exec"
)

// ---------- 1. 哨兵错误、自定义错误与错误链 ----------

var ErrNotFound = errors.New("record not found")

type BizError struct {
	Code    int
	Message string
	Cause   error
}

func (e *BizError) Error() string {
	return fmt.Sprintf("BizError(code=%d, msg=%s)", e.Code, e.Message)
}

// Unwrap 让 errors.Is / errors.As 能继续顺着错误链往下拆
func (e *BizError) Unwrap() error {
	return e.Cause
}

func repoFindUser(id int) error {
	if id == 404 {
		return fmt.Errorf("db query user_id=%d: %w", id, ErrNotFound)
	}
	if id == 403 {
		return &BizError{Code: 40301, Message: "账号已被风控冻结", Cause: ErrNotFound}
	}
	return nil
}

func serviceGetProfile(id int) error {
	if err := repoFindUser(id); err != nil {
		return fmt.Errorf("serviceGetProfile failed: %w", err)
	}
	return nil
}

// ---------- 2. defer 四大核心实验 ----------

func demoDeferOrderAndEval() {
	fmt.Println("--- defer LIFO 与参数立刻求值 ---")
	x := 10
	defer fmt.Printf("  [注册第1个/值捕获] 此时 x = %d\n", x)
	defer func() {
		fmt.Printf("  [注册第2个/闭包引用] 执行时 x = %d\n", x)
	}()
	defer fmt.Println("  [注册第3个] 最先执行")
	x = 99
	fmt.Printf("  函数体末尾 x = %d\n", x)
}

func anonReturn() int {
	x := 10
	defer func() {
		x = 99 // 只改了局部变量 x，隐藏的匿名返回值槽位早已拷走了 10
	}()
	return x
}

func namedReturn() (x int) {
	defer func() {
		x = 99 // 直接改写了命名返回值 x 本身！
	}()
	return 10
}

func namedReturnShadow() (x int) {
	y := 10
	defer func() {
		y = 99 // 改的是 y，命名返回值 x 已经被赋成 10 了
	}()
	return y
}

func namedReturnPlusOne() (x int) {
	defer func() {
		x++ // return 0 先给 x 赋值 0，再 defer 把 x 改成 1
	}()
	return 0
}

// 模拟资源追踪，直观对比循环 defer 泄漏 vs 抽出函数及时释放
func simulateLoopDeferLeak(n int) {
	fmt.Println("  [反例] 直接在 for 里 defer Close:")
	for i := 1; i <= n; i++ {
		fmt.Printf("    open file-%d\n", i)
		id := i
		defer fmt.Printf("    close file-%d (延迟到函数返回才全部关!)\n", id)
	}
	fmt.Println("  for 循环结束了，此时一个文件都还没关！")
}

func processOneFile(i int) {
	fmt.Printf("    open file-%d\n", i)
	defer fmt.Printf("    close file-%d (单次循环结束立刻关)\n", i)
}

func simulateLoopDeferSafe(n int) {
	fmt.Println("  [正例] 抽出 helper 函数每轮及时 Close:")
	for i := 1; i <= n; i++ {
		processOneFile(i)
	}
}

// ---------- 3. panic & recover 铁律实验 ----------

func wrongHelperRecover() any {
	return recover() // 间接调用，永远抓不到！
}

func demoRecoverRules() {
	// 场景 A：直接在 defer 函数体内调用 recover() -> 成功
	func() {
		defer func() {
			if r := recover(); r != nil {
				fmt.Printf("  [场景 A 成功] 直接在 defer 内 recover 捕获: %v\n", r)
			}
		}()
		panic("boom-in-same-goroutine")
	}()

	// 场景 B：在 defer 调用的二级 helper 中调用 recover() -> 失败！需再套一层捕获兜底
	func() {
		defer func() {
			if r := recover(); r != nil {
				fmt.Printf("  [场景 B 外层兜底] 二级 helper 没抓住，外层才抓住: %v\n", r)
			}
		}()
		defer func() {
			r := wrongHelperRecover()
			fmt.Printf("  [场景 B 内层尝试] wrongHelperRecover() 返回 = %v\n", r)
		}()
		panic("boom-indirect-recover")
	}()

	// 场景 C：在普通代码路径调用 recover() -> 返回 nil
	fmt.Printf("  [场景 C 普通路径] 非 defer 中 recover() 返回 = %v\n", recover())

	// 场景 D：子 goroutine 未捕获的 panic -> 通过子进程实跑证明直接杀崩整个进程！
	cmd := exec.Command(os.Args[0], "--crash-child")
	out, err := cmd.CombinedOutput()
	fmt.Printf("  [场景 D 子协程 panic] 主协程 defer recover 能否救命？不能！子进程退出错误: %v\n", err)
	lines := splitLinesLimit(string(out), 6)
	fmt.Println("  子进程 stderr 前 6 行真实输出:")
	for _, line := range lines {
		fmt.Println("    |", line)
	}
}

func splitLinesLimit(s string, max int) []string {
	var res []string
	start := 0
	for i := 0; i < len(s) && len(res) < max; i++ {
		if s[i] == '\n' {
			line := s[start:i]
			if len(line) > 0 && line[len(line)-1] == '\r' {
				line = line[:len(line)-1]
			}
			res = append(res, line)
			start = i + 1
		}
	}
	if start < len(s) && len(res) < max {
		res = append(res, s[start:])
	}
	return res
}

func runCrashChild() {
	defer func() {
		// 主协程装了 recover，但对子 goroutine 的 panic 毫无办法
		if r := recover(); r != nil {
			fmt.Println("NEVER PRINTED:", r)
		}
	}()
	done := make(chan struct{})
	go func() {
		defer close(done)
		panic("unrecovered panic in child goroutine")
	}()
	<-done
}

func main() {
	if len(os.Args) > 1 && os.Args[1] == "--crash-child" {
		runCrashChild()
		return
	}

	fmt.Println("=== 1. 错误链包装与 errors.Is / errors.As ===")
	err404 := serviceGetProfile(404)
	fmt.Println("err404 =", err404)
	fmt.Println("err404 == ErrNotFound        ->", err404 == ErrNotFound)
	fmt.Println("errors.Is(err404, ErrNotFound) ->", errors.Is(err404, ErrNotFound))

	err403 := serviceGetProfile(403)
	var bizErr *BizError
	fmt.Println("err403 =", err403)
	fmt.Println("errors.As(err403, &bizErr)   ->", errors.As(err403, &bizErr),
		fmt.Sprintf("(code=%d, msg=%s)", bizErr.Code, bizErr.Message))
	fmt.Println("errors.Is(err403, ErrNotFound) (靠 Unwrap 链!) ->", errors.Is(err403, ErrNotFound))

	fmt.Println("\n=== 2. defer 执行顺序、参数求值与返回值改写陷阱 ===")
	demoDeferOrderAndEval()
	fmt.Println("--- 匿名返回值 vs 命名返回值 ---")
	fmt.Println("anonReturn()        =", anonReturn())
	fmt.Println("namedReturn()       =", namedReturn())
	fmt.Println("namedReturnShadow() =", namedReturnShadow())
	fmt.Println("namedReturnPlusOne()=", namedReturnPlusOne())

	fmt.Println("\n=== 3. 循环内 defer 资源泄漏对比 ===")
	simulateLoopDeferLeak(3)
	simulateLoopDeferSafe(3)

	fmt.Println("\n=== 4. panic & recover 四大铁律实测 ===")
	demoRecoverRules()
}
