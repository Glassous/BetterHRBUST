package campus

import (
	"context"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

func TestSyncProgressWhileOneTaskIsStillWaiting(t *testing.T) {
	normal := fakeCampusHandler(t, contextHTML)
	release := make(chan struct{})
	released := false
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/academic/manager/score/studentOwnScore.do" && r.URL.Query().Has("sortColumn") {
			select {
			case <-release:
			case <-r.Context().Done():
				return
			}
			http.Error(w, "blocked score fixture", 503)
			return
		}
		normal.ServeHTTP(w, r)
	}))
	defer func() {
		if !released {
			close(release)
		}
		server.Close()
	}()
	service := NewService(t.TempDir(), time.Now)
	service.client = NewClientAt(service.session, server.URL+"/academic/")
	recorder := newPatchRecorder()
	service.SetWriter(recorder.apply)
	if _, err := service.Login(ctx, LoginRequest{Username: "2023000001", Password: "pw", Captcha: "1234"}); err != nil {
		t.Fatal(err)
	}
	progress := make(chan [2]int, 8)
	result := make(chan struct {
		res SyncResult
		err error
	}, 1)
	go func() {
		res, err := service.Sync(ctx, SyncOptions{Account: "2023000001", OnProgress: func(done, total int) { progress <- [2]int{done, total} }})
		result <- struct {
			res SyncResult
			err error
		}{res, err}
	}()
	for want := 0; want < 6; want++ {
		select {
		case got := <-progress:
			if got != [2]int{want, 6} {
				t.Fatalf("progress %v want %d/6", got, want)
			}
		case <-ctx.Done():
			t.Fatal("fast tasks failed to report before the blocked request")
		}
	}
	select {
	case done := <-result:
		t.Fatalf("completed before held-back task: %+v", done)
	default:
	}
	// A failed fetch is still processed; release the held-back request now.
	close(release)
	released = true
	select {
	case got := <-progress:
		if got != [2]int{6, 6} {
			t.Fatalf("failed item not counted: %v", got)
		}
	case <-time.After(2 * time.Second):
		t.Fatal("missing final progress after failed request")
	}
	select {
	case done := <-result:
		if done.err != nil || len(done.res.Failures) != 1 || done.res.Written == 0 {
			t.Fatalf("partial sync outcome: %+v", done)
		}
	case <-time.After(2 * time.Second):
		t.Fatal("sync did not return after release")
	}
}
