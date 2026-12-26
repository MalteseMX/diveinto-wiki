//go:build ignore

// 实跑方式（在 labs/go 目录下执行）：
//   go run basics/basics_demo.go
//
// 对应文章：docs/02-backend/go/00a-basics-pointers-strings-and-composition.md
package main

import (
	"fmt"
	"strings"
	"unicode/utf8"
	"unsafe"
)

// ---------- 结构体嵌入（组合优于继承） ----------

type BaseEntity struct {
	ID        int64
	CreatedBy string
}

func (b BaseEntity) AuditLabel() string {
	return fmt.Sprintf("[#%d by %s]", b.ID, b.CreatedBy)
}

type Order struct {
	BaseEntity // 匿名嵌入：字段与方法自动提升到 Order
	AmountFen  int64
}

// 遮蔽（Shadowing）方法：模拟“重写”，但底层仍是组合而非继承
func (o Order) AuditLabel() string {
	return fmt.Sprintf("Order%s %.2f元", o.BaseEntity.AuditLabel(), float64(o.AmountFen)/100)
}

// ---------- 隐式接口（Duck Typing） ----------

type Notifier interface {
	Send(to, msg string) string
}

type EmailNotifier struct{ From string }

func (e EmailNotifier) Send(to, msg string) string {
	return fmt.Sprintf("Email(%s -> %s): %s", e.From, to, msg)
}

type SmsNotifier struct{ Vendor string }

func (s *SmsNotifier) Send(to, msg string) string {
	return fmt.Sprintf("SMS[%s](-> %s): %s", s.Vendor, to, msg)
}

func notifyAll(list []Notifier, to, msg string) {
	for _, n := range list {
		fmt.Println(" ", n.Send(to, msg))
	}
}

// ---------- 值接收者 vs 指针接收者 ----------

type Counter struct {
	Name  string
	Count int
}

func (c Counter) IncByValue() {
	c.Count++ // 修改的是副本，外部完全看不到
}

func (c *Counter) IncByPointer() {
	c.Count++ // 修改的是原结构体
}

type User struct {
	Name string
	Age  int
}

func main() {
	fmt.Println("=== 1. 零值哲学（Zero Values） ===")
	var (
		n   int
		f   float64
		ok  bool
		str string
		p   *int
		sl  []int
		m   map[string]int
		u   User
	)
	fmt.Printf("int=%d, float64=%.1f, bool=%v, string=%q\n", n, f, ok, str)
	fmt.Printf("ptr=%v (nil:%v), slice=%v (nil:%v), map=%v (nil:%v)\n",
		p, p == nil, sl, sl == nil, m, m == nil)
	fmt.Printf("struct=%+v\n", u)

	fmt.Println("\n=== 2. 值语义、指针与 new vs make ===")
	a := 10
	b := a // 值拷贝，各自独立
	b = 20
	pa := &a
	*pa = 99
	fmt.Printf("a=%d, b=%d, *pa=%d, ptrSize=%dB\n", a, b, *pa, unsafe.Sizeof(pa))

	pNum := new(int) // 返回 *int，指向零值 0
	sMade := make([]int, 2, 4)
	mMade := make(map[string]int)
	mMade["go"] = 127
	fmt.Printf("new(int) -> type=%T, val=%d\n", pNum, *pNum)
	fmt.Printf("make([]int,2,4) -> type=%T, len=%d, cap=%d, val=%v\n",
		sMade, len(sMade), cap(sMade), sMade)
	fmt.Printf("make(map[string]int) -> type=%T, val=%v\n", mMade, mMade)

	fmt.Println("\n=== 3. UTF-8 字符串底层：len / 下标 / rune 遍历 ===")
	text := "Hi你好🚀"
	fmt.Printf("text=%q\n", text)
	fmt.Printf("len(text) [字节数]           = %d\n", len(text))
	fmt.Printf("utf8.RuneCountInString(text) = %d\n", utf8.RuneCountInString(text))
	fmt.Printf("text[0] = %d (%q)  <-- ASCII 安全\n", text[0], text[0])
	fmt.Printf("text[2] = 0x%x (%q) <-- 惨案！只是 '你' 的第 1 个 UTF-8 字节\n", text[2], text[2])
	fmt.Printf("'你' 的完整 UTF-8 字节 = % X\n", []byte("你"))

	var runeTrace []string
	for i, r := range text {
		runeTrace = append(runeTrace, fmt.Sprintf("byteIdx=%d:%c(U+%04X)", i, r, r))
	}
	fmt.Println("for i, r := range text ->", strings.Join(runeTrace, " | "))

	runes := []rune(text)
	runes[2] = '您'
	fmt.Printf("转为 []rune 改字符后再转回 string: %q (原串未变: %q)\n", string(runes), text)

	fmt.Println("\n=== 4. for range 值拷贝陷阱与 Go 1.22+ 循环变量修复 ===")
	users := []User{{Name: "Alice", Age: 20}, {Name: "Bob", Age: 22}}
	for _, usr := range users {
		usr.Age = 99 // 改的是副本！
	}
	fmt.Println("直接改 range 副本后:", users)

	for i := range users {
		users[i].Age += 10 // 通过下标改原切片元素
	}
	fmt.Println("通过下标改原切片后:", users)

	funcs := make([]func() int, 0, 3)
	for i := 0; i < 3; i++ {
		funcs = append(funcs, func() int { return i })
	}
	fmt.Printf("Go 1.22+ 闭包捕获循环变量 i: [%d, %d, %d]\n", funcs[0](), funcs[1](), funcs[2]())

	fmt.Println("\n=== 5. 组合（嵌入）与隐式接口多态 ===")
	ord := Order{
		BaseEntity: BaseEntity{ID: 1001, CreatedBy: "max"},
		AmountFen:  19900,
	}
	fmt.Println("提升字段 ord.ID =", ord.ID, "| ord.CreatedBy =", ord.CreatedBy)
	fmt.Println("外层方法 ord.AuditLabel()           =", ord.AuditLabel())
	fmt.Println("内层方法 ord.BaseEntity.AuditLabel() =", ord.BaseEntity.AuditLabel())

	// EmailNotifier 是值接收者（值/指针都能满足 Notifier）
	// SmsNotifier 是指针接收者（只能用 &SmsNotifier{} 满足 Notifier！）
	notifiers := []Notifier{
		EmailNotifier{From: "ops@example.com"},
		&SmsNotifier{Vendor: "Aliyun"},
	}
	notifyAll(notifiers, "alice", "订单已支付")

	fmt.Println("\n=== 6. 值接收者 vs 指针接收者 ===")
	c := Counter{Name: "visits", Count: 0}
	c.IncByValue()
	fmt.Println("调用 IncByValue() 后:", c.Count)
	c.IncByPointer() // 编译器自动取址 (&c).IncByPointer()
	c.IncByPointer()
	fmt.Println("调用两次 IncByPointer() 后:", c.Count)
}
