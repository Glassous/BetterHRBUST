package repository

import (
	"context"
	"errors"
	"time"

	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/mongo"
	"go.mongodb.org/mongo-driver/mongo/options"

	"github.com/Glassous/BetterHRBUST/server/internal/model"
)

// ReleaseRepository 持久化 Release 元数据、附件转存状态与同步游标。
type ReleaseRepository struct {
	releases *mongo.Collection
	state    *mongo.Collection
}

// NewReleaseRepository 构造 Release 仓储。
func NewReleaseRepository(db *mongo.Database) *ReleaseRepository {
	return &ReleaseRepository{
		releases: db.Collection(model.ReleaseCollection),
		state:    db.Collection(model.ReleaseStateCollection),
	}
}

// UpsertRelease 按 tag（_id）覆盖写入一版 Release。
func (r *ReleaseRepository) UpsertRelease(ctx context.Context, doc *model.Release) error {
	if doc.PublishedAt.IsZero() {
		doc.PublishedAt = time.Now().UTC()
	}
	_, err := r.releases.ReplaceOne(ctx, bson.M{"_id": doc.ID}, doc, options.Replace().SetUpsert(true))
	return err
}

// GetRelease 按 tag 查询 Release；不存在返回 ErrNotFound。
func (r *ReleaseRepository) GetRelease(ctx context.Context, tag string) (*model.Release, error) {
	var doc model.Release
	err := r.releases.FindOne(ctx, bson.M{"_id": tag}).Decode(&doc)
	if errors.Is(err, mongo.ErrNoDocuments) {
		return nil, ErrNotFound
	}
	if err != nil {
		return nil, err
	}
	return &doc, nil
}

// ListReleasesByPublishedDesc 按发布时间倒序列出已保存的 Release（含当前版与回退历史）。
func (r *ReleaseRepository) ListReleasesByPublishedDesc(ctx context.Context, limit int64) ([]model.Release, error) {
	if limit <= 0 {
		limit = 20
	}
	cur, err := r.releases.Find(ctx, bson.M{}, options.Find().
		SetSort(bson.D{{Key: "publishedAt", Value: -1}, {Key: "_id", Value: -1}}).
		SetLimit(limit))
	if err != nil {
		return nil, err
	}
	defer cur.Close(ctx)
	out := make([]model.Release, 0)
	for cur.Next(ctx) {
		var doc model.Release
		if err := cur.Decode(&doc); err != nil {
			return nil, err
		}
		out = append(out, doc)
	}
	return out, cur.Err()
}

// DeleteRelease 删除指定 tag 的元数据记录。
func (r *ReleaseRepository) DeleteRelease(ctx context.Context, tag string) error {
	_, err := r.releases.DeleteOne(ctx, bson.M{"_id": tag})
	return err
}

// GetSyncState 读取同步状态；首次运行时返回零值默认状态（不报错）。
func (r *ReleaseRepository) GetSyncState(ctx context.Context) (*model.ReleaseSyncState, error) {
	var doc model.ReleaseSyncState
	err := r.state.FindOne(ctx, bson.M{"_id": model.ReleaseStateDocumentID}).Decode(&doc)
	if errors.Is(err, mongo.ErrNoDocuments) {
		return &model.ReleaseSyncState{ID: model.ReleaseStateDocumentID}, nil
	}
	if err != nil {
		return nil, err
	}
	return &doc, nil
}

// SaveSyncState 覆盖保存单例同步状态。
func (r *ReleaseRepository) SaveSyncState(ctx context.Context, doc *model.ReleaseSyncState) error {
	doc.ID = model.ReleaseStateDocumentID
	doc.UpdatedAt = time.Now().UTC()
	_, err := r.state.ReplaceOne(ctx, bson.M{"_id": doc.ID}, doc, options.Replace().SetUpsert(true))
	return err
}
