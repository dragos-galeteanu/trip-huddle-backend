-- A group's uploaded picture, processed into two square JPEGs in the bucket.

alter table groups add column picture_path varchar(255);
alter table groups add column picture_small_path varchar(255);
