package repository

import (
	"context"
	"errors"
	"time"

	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/mongo"
	"go.mongodb.org/mongo-driver/mongo/options"
)

const (
	SettingsCollection       = "app_settings"
	trustedOriginsDocumentID = "oauth_trusted_origins"
)

// DefaultTrustedOrigins 是未配置数据库覆盖时的默认可信回调来源。
var DefaultTrustedOrigins = []string{
	"https://hrbustnekohub.vodyanitsa.top",
}

type trustedOriginsDoc struct {
	ID        string    `bson:"_id"`
	Origins   []string  `bson:"origins"`
	UpdatedAt time.Time `bson:"updatedAt"`
}

// SettingsRepository 持久化轻量应用配置（如 OAuth 可信来源域名）。
type SettingsRepository struct {
	collection *mongo.Collection
}

// NewSettingsRepository 构造配置仓储。
func NewSettingsRepository(db *mongo.Database) *SettingsRepository {
	return &SettingsRepository{collection: db.Collection(SettingsCollection)}
}

// GetTrustedOrigins 读取已配置的可信来源列表；未配置时返回默认值。
func (r *SettingsRepository) GetTrustedOrigins(ctx context.Context) ([]string, error) {
	var doc trustedOriginsDoc
	err := r.collection.FindOne(ctx, bson.M{"_id": trustedOriginsDocumentID}).Decode(&doc)
	if errors.Is(err, mongo.ErrNoDocuments) {
		out := make([]string, len(DefaultTrustedOrigins))
		copy(out, DefaultTrustedOrigins)
		return out, nil
	}
	if err != nil {
		return nil, err
	}
	if doc.Origins == nil {
		return []string{}, nil
	}
	return doc.Origins, nil
}

// SetTrustedOrigins 覆盖保存可信来源列表。
func (r *SettingsRepository) SetTrustedOrigins(ctx context.Context, origins []string) error {
	if origins == nil {
		origins = []string{}
	}
	update := bson.M{
		"$set": bson.M{
			"origins":   origins,
			"updatedAt": time.Now().UTC(),
		},
	}
	opts := options.Update().SetUpsert(true)
	_, err := r.collection.UpdateOne(ctx, bson.M{"_id": trustedOriginsDocumentID}, update, opts)
	return err
}
