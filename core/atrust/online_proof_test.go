package atrust

import (
	"context"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"sync/atomic"
	"testing"
)

func TestCheckOnlineRequiresUsableAcademicProxy(t *testing.T) {
	for _, tc := range []struct {
		name                       string
		portalOnline               bool
		tokenPath                  string
		secure                     bool
		status                     int
		renewable, want, wantError bool
	}{
		{"portal only", true, "", false, 200, false, false, false},
		{"valid token", true, "/", false, 200, false, true, false},
		{"wrong path", true, "/unrelated", false, 200, false, false, false},
		{"secure token on cleartext academic endpoint", true, "/", true, 200, false, false, false},
		{"old token denied", true, "/", false, 403, false, false, false},
		{"academic server outage", true, "/", false, 500, false, false, true},
		{"portal session expired but proxy works", false, "/", false, 200, false, true, false},
		{"portal can renew academic token", true, "", false, 200, true, true, false},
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
			sess := OpenSession("", nil)
			sess.SetHosts("127.0.0.1", "127.0.0.1")
			cli := NewClientWithConfig(sess, ClientConfig{PortalOrigin: portal.URL, CASOrigin: portal.URL, AcademicBase: acad.URL + "/academic/"})
			pu, _ := url.Parse(portal.URL)
			sess.SetCookies(pu, []*http.Cookie{{Name: "sid", Value: "synthetic-sid", Path: "/"}, {Name: "sid.sig", Value: "synthetic-sig", Path: "/"}})
			if tc.tokenPath != "" {
				au, _ := url.Parse(acad.URL)
				sess.SetCookies(au, []*http.Cookie{{Name: "sdp_user_token", Value: "synthetic-token", Path: tc.tokenPath, Secure: tc.secure}})
			}
			info, err := cli.CheckOnline(context.Background())
			if (err != nil) != tc.wantError || (info != nil && info.IsOnline) != tc.want {
				t.Errorf("online=%v err=%v; want online=%v err=%v", info, err, tc.want, tc.wantError)
			}
			if visits.Load() == 0 && (tc.portalOnline || tc.tokenPath != "") {
				t.Error("did not probe academic endpoint")
			}
		})
	}
}

func TestLocalProxyTokenMatchesAcademicURL(t *testing.T) {
	for _, tc := range []struct {
		name, domain, path     string
		secure, hostOnly, want bool
	}{
		{"parent domain", ".atrust.hrbust.edu.cn", "/", false, false, true},
		{"academic path", DefaultAcademicHost, "/academic", false, true, true},
		{"portal only", DefaultPortalHost, "/", false, true, false},
		{"other path", DefaultAcademicHost, "/private", false, true, false},
		{"secure only", DefaultAcademicHost, "/", true, true, false},
	} {
		t.Run(tc.name, func(t *testing.T) {
			s := OpenSession("", nil)
			origin, _ := url.Parse("https://" + strings.TrimPrefix(tc.domain, ".") + "/")
			domain := tc.domain
			if tc.hostOnly {
				domain = ""
			}
			s.SetCookies(origin, []*http.Cookie{{Name: "sdp_user_token", Value: "synthetic-token", Domain: domain, Path: tc.path, Secure: tc.secure}})
			if s.HasWebProxyToken() != tc.want || s.Status().Connected != tc.want {
				t.Errorf("HasWebProxyToken=%v status=%+v want=%v", s.HasWebProxyToken(), s.Status(), tc.want)
			}
		})
	}
}
