package atrustproxy

import (
	"encoding/json"
	"github.com/gin-gonic/gin"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

func TestAcademicOnlineProof(t *testing.T) {
	gin.SetMode(gin.TestMode)
	for _, tc := range []struct {
		name                  string
		portalOnline          bool
		tokenPath             string
		secure                bool
		status                int
		renewable, want, fail bool
	}{
		{"portal only", true, "", false, 200, false, false, false},
		{"valid token", true, "/", false, 200, false, true, false},
		{"wrong path", true, "/unrelated", false, 200, false, false, false},
		{"secure token cleartext", true, "/", true, 200, false, false, false},
		{"old token denied", true, "/", false, 403, false, false, false},
		{"upstream unavailable", true, "/", false, 500, false, false, true},
		{"portal expired proxy works", false, "/", false, 200, false, true, false},
		{"renewal", true, "", false, 200, true, true, false},
		{"official landing redirect", true, "/", false, 302, false, true, false},
		{"unrelated redirect", true, "/", false, 302, false, false, false},
		{"javascript verification renewal", true, "", false, 200, true, true, false},
		{"portal outage without token", false, "", false, 200, false, false, true},
		{"portal outage with usable token", false, "/", false, 200, false, true, false},
	} {
		t.Run(tc.name, func(t *testing.T) {
			var visits atomic.Int32
			var academicURL string
			portal := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				if r.URL.Path == "/controller/v1/public/verify" {
					http.Redirect(w, r, academicURL+"/academic/?renew=1", 302)
					return
				}
				if strings.HasPrefix(tc.name, "portal outage") {
					w.WriteHeader(503)
					return
				}
				if tc.portalOnline {
					w.Write([]byte(`{"code":0,"data":{"isLogin":true}}`))
				} else {
					w.Write([]byte(`{"code":0,"data":{"isLogin":false}}`))
				}
			}))
			defer portal.Close()
			acad := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				visits.Add(1)
				if tc.name == "official landing redirect" {
					http.Redirect(w, r, "http://jwzx.hrbust.edu.cn/academic/index.jsp", 302)
					return
				}
				if tc.name == "unrelated redirect" {
					http.Redirect(w, r, "https://example.invalid/", 302)
					return
				}
				if tc.name == "javascript verification renewal" && r.URL.Query().Get("renew") == "" {
					w.Write([]byte("<script>var locationUrl = '" + portal.URL + "/controller/v1/public/verify';</script>"))
					return
				}
				if tc.renewable {
					http.SetCookie(w, &http.Cookie{Name: "sdp_user_token", Value: "synthetic-renewed", Path: "/"})
				}
				w.WriteHeader(tc.status)
				w.Write([]byte("<html>synthetic academic page</html>"))
			}))
			defer acad.Close()
			academicURL = acad.URL
			h := New(Config{PortalOrigin: portal.URL, CASOrigin: portal.URL, AcademicOrigin: acad.URL})
			r := gin.New()
			h.RegisterRoutes(r)
			s := &userSession{id: "synthetic-session", lastActive: time.Now(), gwJar: newScopedJar(), casJar: newScopedJar()}
			h.sessions[s.id] = s
			pu, _ := url.Parse(portal.URL)
			s.gwJar.SetCookies(pu, []*http.Cookie{{Name: "sid", Value: "synthetic-sid", Path: "/"}, {Name: "sid.sig", Value: "synthetic-sig", Path: "/"}})
			if tc.tokenPath != "" {
				u, _ := url.Parse(acad.URL)
				s.gwJar.SetCookies(u, []*http.Cookie{{Name: "sdp_user_token", Value: "synthetic-token", Path: tc.tokenPath, Secure: tc.secure}})
			}
			request := func(method, path string) (int, map[string]any) {
				req := httptest.NewRequest(method, path, nil)
				req.AddCookie(&http.Cookie{Name: SessionCookieName, Value: s.id})
				req.Header.Set("X-Requested-With", "XMLHttpRequest")
				w := httptest.NewRecorder()
				r.ServeHTTP(w, req)
				p := map[string]any{}
				json.Unmarshal(w.Body.Bytes(), &p)
				return w.Code, p
			}
			_, before := request("GET", "/__atrust/status")
			wantCached := tc.tokenPath == "/" && !tc.secure
			if before["connected"] != wantCached {
				t.Errorf("local status=%v want=%v", before, wantCached)
			}
			code, p := request("POST", "/__atrust/check")
			if tc.fail {
				if code != 502 {
					t.Errorf("outage code=%d payload=%v", code, p)
				}
			} else if code != 200 || p["online"] != tc.want || p["hasWebProxy"] != tc.want {
				t.Errorf("code=%d payload=%v want=%v", code, p, tc.want)
			}
			if visits.Load() == 0 && (tc.portalOnline || tc.tokenPath != "") {
				t.Error("academic endpoint not probed")
			}
		})
	}
}
