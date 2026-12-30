package campus

import (
	"bytes"
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"net/url"
	"strconv"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

const loginFormPath = "j_acegi_security_check"

// 登录 / 登出。
//
// 与 `web/src/composables/useSession.js` 的 login / logout 对齐：
//   1. 提交 j_acegi_security_check（学号 / 密码 / 验证码）；
//   2. 取内部学生 ID 和学年学期，优先使用本学期课程页；
//   3. 用 showPersonalInfo.do 取档案，并校验档案学号与输入一致；
//   4. 一次性写入图形界面读的那批缓存键，图形界面打开即已登录。

// LoginRequest 是一次登录所需的输入。
type LoginRequest struct {
	Username string
	Password string
	Captcha  string
	// Remember 为真时把学号与密码（XOR 混淆后）写进共享缓存，供两个界面预填。
	Remember bool
}

// LoginResult 是登录成功的产物。
type LoginResult struct {
	StudentNumber string
	InternalID    string
	Year          string
	Term          string
	Profile       Profile
	// Warnings 是非致命问题（例如校历接口失败）。
	Warnings []string
}

// Captcha 拉取一次验证码图片（原样字节）。
//
// 不依赖响应头：教务有时不写 Content-Type，有时写 octet-stream，
// 浏览器靠嗅探就能显示，这里同样以文件头为准；文件头不认识但
// Content-Type 声明是图片时也放行，交给解码器兜底（与 web 端一致）。
func (s *Service) Captcha(ctx context.Context) ([]byte, error) {
	response, err := s.clientFor().Get(ctx, fmt.Sprintf("getCaptcha.do?_t=%d", time.Now().UnixMilli()))
	if err != nil {
		return nil, err
	}
	if len(response.Body) == 0 {
		return nil, errors.New("验证码接口没有返回内容，请稍后重试")
	}
	if looksLikeImage(response.Body) || strings.HasPrefix(strings.ToLower(strings.TrimSpace(response.ContentType)), "image/") {
		return response.Body, nil
	}
	if isLoginPage(response.HTML) {
		// 会话被清掉时验证码接口会直接吐登录页
		return nil, errors.New("教务返回了登录页，请稍后重试")
	}
	contentType := strings.TrimSpace(response.ContentType)
	if contentType == "" {
		contentType = "未声明"
	}
	return nil, fmt.Errorf("验证码接口返回的不是图片（Content-Type: %s），请稍后重试", contentType)
}

// looksLikeImage 按文件头判断图片格式（PNG / JPEG / GIF / BMP / WebP）。
// 部分镜像会在图片前垫空白或 BOM，浏览器嗅探会跳过，这里同样容忍。
func looksLikeImage(body []byte) bool {
	body = bytes.TrimLeft(body, " \t\r\n\x00")
	body = bytes.TrimPrefix(body, []byte("\xef\xbb\xbf"))
	switch {
	case len(body) >= 8 && bytes.HasPrefix(body, []byte("\x89PNG\r\n\x1a\n")):
		return true
	case len(body) >= 3 && body[0] == 0xFF && body[1] == 0xD8 && body[2] == 0xFF:
		return true
	case len(body) >= 6 && (bytes.HasPrefix(body, []byte("GIF87a")) || bytes.HasPrefix(body, []byte("GIF89a"))):
		return true
	case len(body) >= 2 && bytes.HasPrefix(body, []byte("BM")):
		return true
	case len(body) >= 12 && bytes.HasPrefix(body, []byte("RIFF")) && bytes.Equal(body[8:12], []byte("WEBP")):
		return true
	default:
		return false
	}
}

// CheckCaptcha 调用教务的前置校验接口；失败不作为阻断条件（与前端一致）。
func (s *Service) CheckCaptcha(ctx context.Context, code string) bool {
	response, err := s.clientFor().PostForm(ctx, "checkCaptcha.do?captchaCode="+url.QueryEscape(code), url.Values{})
	if err != nil {
		return true
	}
	return strings.EqualFold(strings.TrimSpace(response.HTML), "true")
}

// CheckSession 检测当前教务会话是否仍然有效（未过期）。
func (s *Service) CheckSession(ctx context.Context) bool {
	return s.VerifySession(ctx) == nil
}

// VerifySession 用个人档案验证会话。请求失败或档案结构无法识别时返回原错误，供调用方保留会话。
func (s *Service) VerifySession(ctx context.Context) error {
	if !s.session.HasCookies() {
		return ErrSessionExpired
	}
	_, err := s.profileForAccount(ctx, s.session.StudentNumber())
	return err
}

var errUnexpectedAccount = errors.New("档案账号与当前登录账号不一致")

// Login 完成一次登录并写回共享缓存。
func (s *Service) Login(ctx context.Context, request LoginRequest) (LoginResult, error) {
	username := strings.TrimSpace(request.Username)
	password := strings.TrimSpace(request.Password)
	captcha := strings.TrimSpace(request.Captcha)
	switch {
	case username == "":
		return LoginResult{}, errors.New("请输入学号")
	case password == "":
		return LoginResult{}, errors.New("请输入密码")
	case captcha == "":
		return LoginResult{}, errors.New("请输入验证码")
	}

	form := url.Values{}
	form.Set("j_username", username)
	form.Set("j_password", password)
	form.Set("j_captcha", captcha)
	response, err := s.clientFor().PostForm(ctx, loginFormPath, form)
	if err != nil {
		return LoginResult{}, err
	}
	if response.Status >= 400 {
		return LoginResult{}, fmt.Errorf("教务系统登录请求失败（HTTP %d），请稍后重试", response.Status)
	}
	if isLoginPage(response.HTML) || containsAny(visibleText(response.HTML), loginFailureMarkers) {
		return LoginResult{}, errors.New(loginFailureReason(response.HTML))
	}

	profile, err := s.profileForAccount(ctx, username)
	if errors.Is(err, errUnexpectedAccount) {
		_ = s.Logout(ctx)
		return LoginResult{}, errors.New("教务返回的账号与输入学号不一致，请刷新验证码重新登录")
	}
	if err != nil {
		return LoginResult{}, err
	}
	contextInfo, err := s.studentContext(ctx)
	if err != nil {
		return LoginResult{}, err
	}
	if err := ctx.Err(); err != nil {
		return LoginResult{}, err
	}
	profile.InternalID = contextInfo.StudentID

	previous := strings.TrimSpace(s.session.StudentNumber())
	// Logout removes the session owner but deliberately keeps offline data.
	// The last committed profile is the owner of that data, not the remembered
	// login form value (which need not describe the cache).
	snapshot := store.ReadSnapshot(s.dir)
	if snapshot.LoadError != "" {
		return LoginResult{}, errors.New(snapshot.LoadError)
	}
	cachedOwner := strings.TrimSpace(snapshot.Profile().StudentNumber)
	differentOwner := (previous != "" && previous != username) || (cachedOwner != "" && cachedOwner != username)
	unknownOwner := previous == "" && cachedOwner == ""
	s.session.SetStudentNumber(username)
	if err := s.session.Save(); err != nil {
		return LoginResult{}, err
	}

	patch := Patch{Set: map[string]string{}}
	patch.Set[KeySessionFlag] = "true"
	patch.Set[KeyLastLogin] = strconv.FormatInt(time.Now().UnixMilli(), 10)
	if contextInfo.Courses != nil {
		patch.Set[KeyCurrentCourses] = encodeJSON(contextInfo.Courses)
	}
	patch.Set[KeyProfile] = encodeJSON(profile)
	if request.Remember {
		patch.Set[KeySavedNumber] = username
		if encoded, encodeErr := obfuscateCredential(username, password); encodeErr == nil {
			patch.Set[KeySavedCredential] = encoded
		}
	} else {
		patch.Delete = append(patch.Delete, KeySavedNumber, KeySavedCredential)
	}

	// 换账号时必须清掉旧账号的数据缓存，否则两个账号的成绩会混在一起
	if differentOwner || unknownOwner {
		// Clear unowned legacy data conservatively, and desktop-only remote
		// caches as well. Keep values freshly acquired for this account; the
		// shared writer applies Set before Delete.
		for _, key := range append(append([]string(nil), DataKeys...), model.DesktopCacheKeys()...) {
			if _, fresh := patch.Set[key]; fresh {
				continue
			}
			if differentOwner || snapshot.HasKey(key) {
				patch.Delete = append(patch.Delete, key)
			}
		}
	}
	// Establish current remote term immediately, but local edits remain gated by complete timetable snapshots.
	patch.Set[model.KeyAcademicTerm] = encodeJSON(newAcademicTermContext(username, contextInfo.StudentID, contextInfo.Year, contextInfo.Term, s.now()))
	deleted := patch.Delete[:0]
	for _, key := range patch.Delete {
		if key != model.KeyAcademicTerm {
			deleted = append(deleted, key)
		}
	}
	patch.Delete = deleted
	// 登录成功即清除「会话已失效」标记
	patch.Delete = append(patch.Delete, KeySessionExpired)

	if err := s.write(patch); err != nil {
		return LoginResult{}, err
	}

	return LoginResult{
		StudentNumber: username,
		InternalID:    contextInfo.StudentID,
		Year:          contextInfo.Year,
		Term:          contextInfo.Term,
		Profile:       profile,
	}, nil
}

// Logout 结束教务会话，并把本地标记为「会话已失效、可离线查看」。
func (s *Service) Logout(ctx context.Context) error {
	// 服务端登出失败不应阻断本地清理
	_, _ = s.clientFor().Get(ctx, "logout_security_check")

	if err := s.session.Clear(); err != nil {
		return err
	}
	patch := Patch{
		Set:    map[string]string{KeySessionExpired: "true"},
		Delete: []string{KeySessionFlag, KeyLastLogin},
	}
	return s.write(patch)
}

// studentContext 拉取教务上下文；会话失效时返回 ErrSessionExpired。
func (s *Service) studentContext(ctx context.Context) (StudentContext, error) {
	client := s.clientFor()
	var info StudentContext
	if source, err := studentPage(ctx, client, "student/currcourse/currcourse.jsdo"); err == nil {
		info = parseStudentContext(source)
	}
	if info.StudentID != "" && isDigits(info.Year) && (info.Term == "1" || info.Term == "2") {
		return info, nil
	}

	// 学籍页提供课表使用的明文 ID。
	if info.StudentID == "" {
		record, err := studentPage(ctx, client, "student/studentinfo/studentInfoModifyIndex.do")
		if err != nil {
			return StudentContext{}, err
		}
		info.StudentID = parseStudentRecordID(record)
		if info.StudentID == "" {
			return StudentContext{}, errors.New("教务学籍页缺少内部学生 ID")
		}
	}

	// 成绩页的默认选项提供完整学期；缺失时留空，由调用方保留旧课表。
	scores, err := studentPage(ctx, client, "manager/score/studentOwnScore.do")
	info.Year, info.Term = "", ""
	if err == nil {
		info.Year, info.Term = parseSelectedSemester(scores)
	}
	return info, nil
}

func studentPage(ctx context.Context, client *Client, path string) (string, error) {
	response, err := client.Get(ctx, path)
	if err != nil {
		return "", err
	}
	if response.Status == http.StatusUnauthorized || isLoginPage(response.HTML) {
		return "", ErrSessionExpired
	}
	if response.Status != http.StatusOK {
		return "", fmt.Errorf("教务请求失败（HTTP %d）", response.Status)
	}
	if err := checkUrupError(response.HTML); err != nil {
		return "", err
	}
	return response.HTML, nil
}

// personalInfo 拉取学籍档案；只有登录提示或 401 表示会话失效。
func (s *Service) personalInfo(ctx context.Context) (Profile, error) {
	source, err := studentPage(ctx, s.clientFor(), "showPersonalInfo.do")
	if err != nil {
		return Profile{}, err
	}
	profile := parsePersonalInfo(source)
	if profile.StudentNumber == "" {
		return Profile{}, errors.New("教务个人资料页缺少账号字段")
	}
	return profile, nil
}

func (s *Service) profileForAccount(ctx context.Context, account string) (Profile, error) {
	profile, err := s.personalInfo(ctx)
	if err == nil && account != "" && profile.StudentNumber != account {
		return Profile{}, errUnexpectedAccount
	}
	return profile, err
}

// StudentIdentity 是对外身份授权（类 OAuth）允许披露的非敏感学籍信息。
// 绝不包含姓名、身份证号、手机号、邮箱、地址、照片、密码或教务 Cookie。
type StudentIdentity struct {
	StudentNumber string `json:"student_id"`
	College       string `json:"college,omitempty"`
	Major         string `json:"major,omitempty"`
	Grade         string `json:"grade,omitempty"`
	ClassName     string `json:"class_name,omitempty"`
	StudentType   string `json:"student_type,omitempty"`
	Status        string `json:"status,omitempty"`
	StatusKnown   bool   `json:"-"`
}

// LiveStudentIdentity 强制绕过本地缓存，直接向教务在线验证会话并拉取实时学籍身份。
// 未登录、无 Cookie 或会话已过期时均返回 ErrSessionExpired。
func (s *Service) LiveStudentIdentity(ctx context.Context) (StudentIdentity, error) {
	if !s.session.HasCookies() {
		return StudentIdentity{}, ErrSessionExpired
	}
	profile, err := s.personalInfo(ctx)
	if err != nil {
		return StudentIdentity{}, err
	}
	studentNumber := strings.TrimSpace(profile.StudentNumber)
	if studentNumber == "" {
		return StudentIdentity{}, ErrSessionExpired
	}
	return StudentIdentity{
		StudentNumber: studentNumber,
		College:       strings.TrimSpace(profile.College),
		Major:         strings.TrimSpace(profile.Major),
		Grade:         strings.TrimSpace(profile.Grade),
		ClassName:     strings.TrimSpace(profile.ClassName),
		StudentType:   strings.TrimSpace(profile.StudentType),
		Status:        strings.TrimSpace(profile.Status),
		StatusKnown:   profile.StatusKnown,
	}, nil
}

// StudentPhoto 拉取学籍页里的学生照片（需要有效会话）。
func (s *Service) StudentPhoto(ctx context.Context, photoURL string) ([]byte, error) {
	path := strings.TrimSpace(photoURL)
	if path == "" {
		return nil, errors.New("学籍档案未提供照片地址")
	}
	response, err := s.clientFor().Get(ctx, path)
	if err != nil {
		return nil, err
	}
	if isLoginPage(response.HTML) {
		return nil, ErrSessionExpired
	}
	return response.Body, nil
}

// containsAny 判断文本是否包含任一标记。
func containsAny(text string, markers []string) bool {
	for _, marker := range markers {
		if strings.Contains(text, marker) {
			return true
		}
	}
	return false
}

// encodeJSON 把值编码成前端写入缓存时使用的紧凑 JSON。
func encodeJSON(value any) string {
	encoded, err := json.Marshal(value)
	if err != nil {
		return "null"
	}
	return string(encoded)
}

// ---------- 「记住密码」的混淆（与 savedCredential.js 完全一致） ----------

// credentialMask 是混淆密钥，只用于避免明文落盘，不承担加密职责。
const credentialMask = "better-hrbust-local-credential-v1"

// obfuscateCredential 把学号密码混淆成 `{"username":…,"password":…}` 字符串。
func obfuscateCredential(username, password string) (string, error) {
	payload := map[string]string{
		"username": username,
		"password": base64.StdEncoding.EncodeToString(xorBytes([]byte(password))),
	}
	encoded, err := json.Marshal(payload)
	if err != nil {
		return "", err
	}
	return string(encoded), nil
}

// xorBytes 用固定密钥异或，加解密同一实现。
func xorBytes(input []byte) []byte {
	out := make([]byte, len(input))
	for index := range input {
		out[index] = input[index] ^ credentialMask[index%len(credentialMask)]
	}
	return out
}

// decodeBase64 解码「记住密码」里的密码载荷。
func decodeBase64(encoded string) ([]byte, error) {
	return base64.StdEncoding.DecodeString(encoded)
}
