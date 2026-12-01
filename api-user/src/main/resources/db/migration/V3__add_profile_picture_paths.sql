-- Pictures uploaded to the bucket, processed into JPEGs. When set they are served instead of the URL columns.

alter table user_profiles add column profile_picture_path varchar(255);
alter table user_profiles add column profile_picture_small_path varchar(255);
alter table user_profiles add column cover_picture_path varchar(255);
